package battleships.bot.posterior
import battleships.bot.core.BoardKnowledge
import battleships.bot.core.CELL_COUNT
import battleships.bot.core.DensityScorer
import battleships.bot.core.FLEET_SIZES
import battleships.bot.core.PlacementTable
import battleships.bot.core.RandomFleetPlanner
import battleships.bot.core.SequentialFleetGenerator
import battleships.bot.core.UniformFleetGenerator
import battleships.bot.core.pickHighestScore
import jd.mg.ships.tournament.api.Bot
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/** What the bot assumes about how the enemy laid out its fleet. */
enum class LayoutPrior {
    /** Every legal layout equally likely ([UniformFleetGenerator]). */
    UNIFORM,

    /** Ships placed one by one, each uniformly among legal spots ([SequentialFleetGenerator]). */
    SEQUENTIAL,

    /** A fixed blend of both posteriors, weighted by `sequentialShare`. */
    MIXTURE,
}

/**
 * Shoots the cell most likely to hold a ship under an explicit model of the enemy's layout generator.
 *
 * Every turn it draws random complete layouts consistent with all observations ([LayoutSampler]),
 * weights them by how likely the assumed generator is to produce them, and shoots the cell with the
 * highest weighted occupancy. If sampling yields too few layouts, it falls back to [DensityScorer].
 *
 * [LayoutPrior.MIXTURE] blends the two posteriors with fixed weights; it does not try to infer the
 * enemy's generator during a game, because one game carries too little evidence to matter in time.
 *
 * The most likely cell is not always next to an unresolved hit: two cells away it may belong to the
 * hit ship *or* to another one. With [focusOnHits] the bot instead finishes hit ships first: while a
 * hit is unresolved it scores cells by the probability that the *hit* ship occupies them.
 */
class PosteriorBot(
    private val random: Random = Random.Default,
    private val prior: LayoutPrior = LayoutPrior.MIXTURE,
    private val focusOnHits: Boolean = false,
    private val sequentialShare: Double = DEFAULT_SEQUENTIAL_SHARE,
    private val samples: Int = DEFAULT_SAMPLES,
) : Bot {
    init {
        require(sequentialShare in 0.0..1.0) { "sequentialShare must be within 0..1" }
        require(samples > 0) { "samples must be positive" }
    }

    private val planner = RandomFleetPlanner(random, UniformFleetGenerator())
    private val knowledge = BoardKnowledge()

    override fun placeShip(ownFleet: List<ShipPlacement>, remainingShipSizes: List<Int>): ShipPlacement =
        planner.nextShip(ownFleet, remainingShipSizes)

    override fun chooseShot(availablePositions: List<Position>): Position {
        val scores = try {
            posteriorScores() ?: DensityScorer.scores(knowledge)
        } catch (_: RuntimeException) {
            null
        }
        return pickHighestScore(scores, availablePositions, random)
    }

    override fun onShotResult(shot: Shot) = knowledge.record(shot)

    internal fun posteriorScores(): DoubleArray? {
        val deadline = System.nanoTime() + TIME_BUDGET_NANOS
        val result = LayoutSampler(knowledge, random).run(samples, deadline)
        if (result.accepted < MIN_ACCEPTED_SAMPLES) return null
        val hitShipsOnly = focusOnHits && knowledge.hasOpenHits
        return when (prior) {
            LayoutPrior.UNIFORM -> result.occupancy(LayoutSampler.Model.UNIFORM, hitShipsOnly)
            LayoutPrior.SEQUENTIAL -> result.occupancy(LayoutSampler.Model.SEQUENTIAL, hitShipsOnly)

            LayoutPrior.MIXTURE -> {
                val uniform = result.occupancy(LayoutSampler.Model.UNIFORM, hitShipsOnly)
                val sequential = result.occupancy(LayoutSampler.Model.SEQUENTIAL, hitShipsOnly)
                DoubleArray(CELL_COUNT) { (1 - sequentialShare) * uniform[it] + sequentialShare * sequential[it] }
            }
        }
    }

    companion object {
        const val DEFAULT_SAMPLES = 6_000
        const val DEFAULT_SEQUENTIAL_SHARE = 0.6
        private const val MIN_ACCEPTED_SAMPLES = 20
        private const val TIME_BUDGET_NANOS = 100_000_000L
    }
}

internal class LayoutSampler(private val knowledge: BoardKnowledge, private val random: Random) {
    enum class Model { UNIFORM, SEQUENTIAL }

    class Result(
        private val layouts: List<IntArray>,
        private val logWeights: Map<Model, DoubleArray>,
        private val hitsLo: Long,
        private val hitsHi: Long,
    ) {
        val accepted: Int get() = layouts.size

        fun effectiveSampleSize(model: Model): Double {
            val logs = logWeights.getValue(model)
            val max = logs.maxOrNull() ?: return 0.0
            val weights = logs.map { exp(it - max) }
            return weights.sum().let { it * it } / weights.sumOf { it * it }
        }

        fun occupancy(model: Model, hitShipsOnly: Boolean = false): DoubleArray {
            val logs = logWeights.getValue(model)
            val max = logs.maxOrNull() ?: return DoubleArray(CELL_COUNT)
            val occupancy = DoubleArray(CELL_COUNT)
            var total = 0.0
            layouts.forEachIndexed { index, layout ->
                val weight = exp(logs[index] - max)
                total += weight
                for (id in layout) {
                    val coversHit = PlacementTable.cellsLo[id] and hitsLo != 0L || PlacementTable.cellsHi[id] and hitsHi != 0L
                    if (hitShipsOnly && !coversHit) continue
                    for (cell in PlacementTable.cells[id]) occupancy[cell] += weight
                }
            }
            for (cell in occupancy.indices) occupancy[cell] /= total
            return occupancy
        }
    }

    private val sunkBySize: Map<Int, List<Int>> = knowledge.sunkShipIds.groupBy { PlacementTable.placement(it).size }
    private val consistentBySize: Map<Int, IntArray> =
        FLEET_SIZES.distinct().associateWith(knowledge::consistentPlacements)
    private val slotsBySize: Map<Int, List<Int>> = FLEET_SIZES.indices.groupBy { FLEET_SIZES[it] }
    private val maxCandidates = consistentBySize.values.maxOf { it.size }

    fun run(maxSamples: Int, deadlineNanos: Long): Result {
        val layouts = ArrayList<IntArray>()
        val logA = ArrayList<Double>()
        val logB = ArrayList<Double>()
        val draw = Draw()
        for (sample in 0..<maxSamples) {
            if (sample % 64 == 0 && System.nanoTime() > deadlineNanos) break
            if (!draw.sample()) continue
            layouts += draw.unknownShips()
            logA += draw.logWeightUniform
            logB += draw.logWeightSequential
        }
        return Result(
            layouts,
            mapOf(Model.UNIFORM to logA.toDoubleArray(), Model.SEQUENTIAL to logB.toDoubleArray()),
            knowledge.hitsLo,
            knowledge.hitsHi,
        )
    }

    private inner class Draw {
        private val knownShipInSlot = IntArray(FLEET_SIZES.size)
        private val chosen = IntArray(FLEET_SIZES.size)
        private var chosenCount = 0
        private val free = IntArray(maxCandidates)
        private val coveringHit = IntArray(maxCandidates)
        var logWeightUniform = 0.0
            private set
        var logWeightSequential = 0.0
            private set

        fun unknownShips(): IntArray = chosen.copyOf(chosenCount)

        fun sample(): Boolean {
            assignSunkShipsToSlots()
            chosenCount = 0
            logWeightUniform = 0.0
            logWeightSequential = 0.0
            var blockedLo = 0L
            var blockedHi = 0L
            var coveredLo = 0L
            var coveredHi = 0L

            for (slot in FLEET_SIZES.indices) {
                val size = FLEET_SIZES[slot]
                val legal = countFree(PlacementTable.idsOfSize(size), blockedLo, blockedHi)
                val known = knownShipInSlot[slot]
                val id: Int
                if (known >= 0) {
                    id = known
                    logWeightSequential -= ln(legal.toDouble())
                } else {
                    val uncoveredLo = knowledge.hitsLo and coveredLo.inv()
                    val uncoveredHi = knowledge.hitsHi and coveredHi.inv()
                    var freeCount = 0
                    var coveringCount = 0
                    for (candidate in consistentBySize.getValue(size)) {
                        if (PlacementTable.cellsLo[candidate] and blockedLo != 0L ||
                            PlacementTable.cellsHi[candidate] and blockedHi != 0L
                        ) {
                            continue
                        }
                        free[freeCount++] = candidate
                        if (PlacementTable.cellsLo[candidate] and uncoveredLo != 0L ||
                            PlacementTable.cellsHi[candidate] and uncoveredHi != 0L
                        ) {
                            coveringHit[coveringCount++] = candidate
                        }
                    }
                    if (freeCount == 0) return false

                    id = if (coveringCount > 0 && random.nextDouble() < HIT_PROPOSAL_SHARE) {
                        coveringHit[random.nextInt(coveringCount)]
                    } else {
                        free[random.nextInt(freeCount)]
                    }
                    val coversHit = PlacementTable.cellsLo[id] and uncoveredLo != 0L ||
                        PlacementTable.cellsHi[id] and uncoveredHi != 0L
                    val proposal = if (coveringCount == 0) {
                        1.0 / freeCount
                    } else {
                        (1 - HIT_PROPOSAL_SHARE) / freeCount + if (coversHit) HIT_PROPOSAL_SHARE / coveringCount else 0.0
                    }
                    val logProposal = ln(proposal)
                    logWeightUniform -= logProposal
                    logWeightSequential -= ln(legal.toDouble()) + logProposal
                    chosen[chosenCount++] = id
                    coveredLo = coveredLo or PlacementTable.cellsLo[id]
                    coveredHi = coveredHi or PlacementTable.cellsHi[id]
                }
                blockedLo = blockedLo or PlacementTable.zoneLo[id]
                blockedHi = blockedHi or PlacementTable.zoneHi[id]
            }
            return knowledge.hitsLo and coveredLo.inv() == 0L && knowledge.hitsHi and coveredHi.inv() == 0L
        }

        private fun assignSunkShipsToSlots() {
            knownShipInSlot.fill(-1)
            for ((size, sunk) in sunkBySize) {
                val slots = slotsBySize.getValue(size).shuffled(random)
                sunk.forEachIndexed { index, id -> knownShipInSlot[slots[index]] = id }
            }
        }
    }

    private fun countFree(ids: IntArray, blockedLo: Long, blockedHi: Long): Int {
        var count = 0
        for (id in ids) {
            if (PlacementTable.cellsLo[id] and blockedLo == 0L && PlacementTable.cellsHi[id] and blockedHi == 0L) count++
        }
        return count
    }

    private companion object {
        const val HIT_PROPOSAL_SHARE = 0.5
    }
}
