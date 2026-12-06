package battleships.engine

import jd.mg.ships.tournament.api.Bot
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement

/**
 * One bot shooting at a fixed fleet with no opponent: measures shooting strength alone.
 * Unlike [GameEngine] it runs on the caller's thread and has no time limit; it is a benchmark tool.
 */
object SoloGame {

    /** Shots [shooter] needs to sink [fleet]. Throws [IllegalStateException] on an invalid shot. */
    fun shotsToSink(shooter: Bot, fleet: List<ShipPlacement>): Int {
        fleet.forEachIndexed { index, ship ->
            val error = PlacementValidator.validate(fleet.take(index), listOf(ship.size), ship)
            require(error == null) { "illegal fleet: $error" }
        }
        val board = TargetBoard(fleet)
        val fired = HashSet<Position>()
        while (!board.isFleetSunk) {
            val position = shooter.chooseShot(Rules.ALL_POSITIONS.filter { it !in fired })
            check(Rules.isOnBoard(position) && position !in fired) { "invalid shot ${position.describe()}" }
            fired += position
            shooter.onShotResult(board.receiveShot(position))
        }
        return fired.size
    }
}
