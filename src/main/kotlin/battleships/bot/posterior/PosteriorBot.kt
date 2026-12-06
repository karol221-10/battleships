package battleships.bot.posterior
import battleships.bot.core.BoardKnowledge
import battleships.bot.core.BotErrorListener
import battleships.bot.core.CELL_COUNT
import battleships.bot.core.DensityScorer
import battleships.bot.core.RandomFleetPlanner
import battleships.bot.core.SequentialFleetGenerator
import battleships.bot.core.UniformFleetGenerator
import battleships.bot.core.pickHighestScore
import battleships.bot.core.reportSafely
import jd.mg.ships.tournament.api.Bot
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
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
    private val errorListener: BotErrorListener = BotErrorListener.None,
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
        } catch (e: RuntimeException) {
            errorListener.reportSafely("chooseShot", e)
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
