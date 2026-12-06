package battleships.bot.posterior

import battleships.bot.core.BoardKnowledge
import battleships.bot.core.CELL_COUNT
import battleships.bot.core.FLEET_SIZES
import battleships.bot.core.PlacementTable
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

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
                    if (hitShipsOnly && !PlacementTable.overlapsCells(id, hitsLo, hitsHi)) continue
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
        val logUniform = ArrayList<Double>()
        val logSequential = ArrayList<Double>()
        val draw = Draw()
        for (sample in 0..<maxSamples) {
            if (sample % 64 == 0 && System.nanoTime() > deadlineNanos) break
            if (!draw.sample()) continue
            layouts += draw.unknownShips()
            logUniform += draw.logWeightUniform
            logSequential += draw.logWeightSequential
        }
        return Result(
            layouts,
            mapOf(Model.UNIFORM to logUniform.toDoubleArray(), Model.SEQUENTIAL to logSequential.toDoubleArray()),
            knowledge.hitsLo,
            knowledge.hitsHi,
        )
    }

    /**
     * One reusable draw of a complete layout. All state lives in fields, so the per-ship steps below
     * allocate nothing and consume the random numbers in a fixed order.
     */
    private inner class Draw {
        private val knownShipInSlot = IntArray(FLEET_SIZES.size)
        private val chosen = IntArray(FLEET_SIZES.size)
        private var chosenCount = 0
        private val free = IntArray(maxCandidates)
        private val coveringHit = IntArray(maxCandidates)
        private var freeCount = 0
        private var coveringCount = 0
        private var blockedLo = 0L
        private var blockedHi = 0L
        private var coveredLo = 0L
        private var coveredHi = 0L
        private var uncoveredLo = 0L
        private var uncoveredHi = 0L
        var logWeightUniform = 0.0
            private set
        var logWeightSequential = 0.0
            private set

        fun unknownShips(): IntArray = chosen.copyOf(chosenCount)

        fun sample(): Boolean {
            reset()
            for (slot in FLEET_SIZES.indices) {
                val size = FLEET_SIZES[slot]
                val legal = PlacementTable.countFree(PlacementTable.idsOfSize(size), blockedLo, blockedHi)
                val known = knownShipInSlot[slot]
                val id = if (known >= 0) {
                    logWeightSequential -= ln(legal.toDouble())
                    known
                } else {
                    drawUnknownShip(size, legal)
                }
                if (id == NO_SHIP) return false
                block(id)
            }
            return coversAllHits()
        }

        private fun reset() {
            assignSunkShipsToSlots()
            chosenCount = 0
            logWeightUniform = 0.0
            logWeightSequential = 0.0
            blockedLo = 0L
            blockedHi = 0L
            coveredLo = 0L
            coveredHi = 0L
        }

        private fun assignSunkShipsToSlots() {
            knownShipInSlot.fill(-1)
            for ((size, sunk) in sunkBySize) {
                val slots = slotsBySize.getValue(size).shuffled(random)
                sunk.forEachIndexed { index, id -> knownShipInSlot[slots[index]] = id }
            }
        }

        /** Proposes a placement of [size] and updates the weights, or returns [NO_SHIP] if none fits. */
        private fun drawUnknownShip(size: Int, legal: Int): Int {
            collectCandidates(size)
            if (freeCount == 0) return NO_SHIP
            val id = propose()
            val logProposal = ln(proposalProbability(id))
            logWeightUniform -= logProposal
            logWeightSequential -= ln(legal.toDouble()) + logProposal
            chosen[chosenCount++] = id
            cover(id)
            return id
        }

        /** Fills [free] with the consistent placements that fit, and [coveringHit] with those covering a still uncovered hit. */
        private fun collectCandidates(size: Int) {
            uncoveredLo = knowledge.hitsLo and coveredLo.inv()
            uncoveredHi = knowledge.hitsHi and coveredHi.inv()
            freeCount = 0
            coveringCount = 0
            for (candidate in consistentBySize.getValue(size)) {
                if (!PlacementTable.isFree(candidate, blockedLo, blockedHi)) continue
                free[freeCount++] = candidate
                if (PlacementTable.overlapsCells(candidate, uncoveredLo, uncoveredHi)) coveringHit[coveringCount++] = candidate
            }
        }

        private fun propose(): Int = if (coveringCount > 0 && random.nextDouble() < HIT_PROPOSAL_SHARE) {
            coveringHit[random.nextInt(coveringCount)]
        } else {
            free[random.nextInt(freeCount)]
        }

        /** The probability that [propose] returns [id]: a mix of uniform over [free] and uniform over [coveringHit]. */
        private fun proposalProbability(id: Int): Double {
            if (coveringCount == 0) return 1.0 / freeCount
            val coversHit = PlacementTable.overlapsCells(id, uncoveredLo, uncoveredHi)
            return (1 - HIT_PROPOSAL_SHARE) / freeCount + if (coversHit) HIT_PROPOSAL_SHARE / coveringCount else 0.0
        }

        private fun block(id: Int) {
            blockedLo = blockedLo or PlacementTable.zoneLo[id]
            blockedHi = blockedHi or PlacementTable.zoneHi[id]
        }

        private fun cover(id: Int) {
            coveredLo = coveredLo or PlacementTable.cellsLo[id]
            coveredHi = coveredHi or PlacementTable.cellsHi[id]
        }

        private fun coversAllHits(): Boolean = knowledge.hitsLo and coveredLo.inv() == 0L && knowledge.hitsHi and coveredHi.inv() == 0L
    }

    private companion object {
        const val HIT_PROPOSAL_SHARE = 0.5
        const val NO_SHIP = -1
    }
}
