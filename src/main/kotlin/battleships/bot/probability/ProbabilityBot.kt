package battleships.bot.probability
import battleships.bot.core.BoardKnowledge
import battleships.bot.core.DensityScorer
import battleships.bot.core.RandomFleetPlanner
import battleships.bot.core.UniformFleetGenerator
import battleships.bot.core.pickHighestScore
import jd.mg.ships.tournament.api.Bot
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
import kotlin.random.Random

/**
 * Shoots the cell where the most consistent ship placements overlap ([DensityScorer]), switching to
 * exact enumeration of joint layouts when few remain. Places its fleet as a uniformly random legal
 * layout ([UniformFleetGenerator]), which keeps ships off the centre that density shooters favour.
 *
 * Any internal failure falls back to a random available cell, so the bot never makes an invalid move.
 */
class ProbabilityBot(private val random: Random = Random.Default) : Bot {
    private val planner = RandomFleetPlanner(random, UniformFleetGenerator())
    private val knowledge = BoardKnowledge()

    override fun placeShip(ownFleet: List<ShipPlacement>, remainingShipSizes: List<Int>): ShipPlacement =
        planner.nextShip(ownFleet, remainingShipSizes)

    override fun chooseShot(availablePositions: List<Position>): Position {
        val scores = try {
            DensityScorer.scores(knowledge)
        } catch (_: RuntimeException) {
            null
        }
        return pickHighestScore(scores, availablePositions, random)
    }

    override fun onShotResult(shot: Shot) = knowledge.record(shot)
}
