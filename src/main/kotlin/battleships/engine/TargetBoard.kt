package battleships.engine

import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
import jd.mg.ships.tournament.api.ShotResult

/** A player's fleet as seen by the opponent's shots: resolves each shot to miss, hit or sunk. */
class TargetBoard(ships: List<ShipPlacement>) {
    private val shipByCell: Map<Position, ShipPlacement> =
        ships.flatMap { ship -> ship.occupiedCells().map { it to ship } }.toMap()
    private val hitCells = HashSet<Position>()
    private var shipsAfloat = ships.size

    val isFleetSunk: Boolean get() = shipsAfloat == 0

    /** Resolves a shot. The engine guarantees each position is shot at most once. */
    fun receiveShot(position: Position): Shot {
        val ship = shipByCell[position] ?: return Shot(position, ShotResult.MISS)
        hitCells += position
        if (!ship.occupiedCells().all { it in hitCells }) return Shot(position, ShotResult.HIT)
        shipsAfloat--
        return Shot(position, ShotResult.SUNK, ship)
    }
}
