package battleships.bot
import battleships.bot.core.RandomFleetPlanner
import jd.mg.ships.tournament.api.Bot
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import kotlin.random.Random

/** Test double: random legal fleet, random shots. */
class RandomBot(private val random: Random = Random.Default) : Bot {
    private val planner = RandomFleetPlanner(random)

    override fun placeShip(ownFleet: List<ShipPlacement>, remainingShipSizes: List<Int>): ShipPlacement =
        planner.nextShip(ownFleet, remainingShipSizes)

    override fun chooseShot(availablePositions: List<Position>): Position = availablePositions.random(random)
}
