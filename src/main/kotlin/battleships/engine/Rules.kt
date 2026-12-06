package battleships.engine

import jd.mg.ships.tournament.api.Direction
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
import jd.mg.ships.tournament.api.ShotResult

/** Fixed rules of the game: board size and fleet composition. */
object Rules {
    const val BOARD_SIZE = 10

    /** Ship sizes in the order they are offered to a bot during placement. */
    val FLEET_SIZES: List<Int> = listOf(5, 4, 4, 3, 3, 3, 2, 2, 2, 2)

    val ALL_POSITIONS: List<Position> =
        (0..<BOARD_SIZE).flatMap { y -> (0..<BOARD_SIZE).map { x -> Position(x, y) } }

    fun isOnBoard(position: Position): Boolean =
        position.x in 0..<BOARD_SIZE && position.y in 0..<BOARD_SIZE
}

/** Cells occupied by the ship, starting at its position and extending right or down. */
fun ShipPlacement.occupiedCells(): List<Position> = List(size) { offset ->
    when (direction) {
        Direction.HORIZONTAL -> Position(position.x + offset, position.y)
        Direction.VERTICAL -> Position(position.x, position.y + offset)
    }
}

internal fun Position.orthogonalNeighbours(): List<Position> = listOf(
    Position(x - 1, y),
    Position(x + 1, y),
    Position(x, y - 1),
    Position(x, y + 1),
)

/** `(x,y)`: the notation used by the game log. */
fun Position.describe(): String = "($x,$y)"

/** `size=5 pos=(9,3) dir=vertical`: the notation used by the game log. */
fun ShipPlacement.describe(): String =
    "size=$size pos=${position.describe()} dir=${direction.name.lowercase()}"

/** `miss`, `hit` or `sunk ship-size=4`: the notation used by the game log. */
fun Shot.describeResult(): String = when (result) {
    ShotResult.MISS -> "miss"
    ShotResult.HIT -> "hit"
    ShotResult.SUNK -> "sunk ship-size=${requireNotNull(sunkShip) { "SUNK shot without a ship" }.size}"
}
