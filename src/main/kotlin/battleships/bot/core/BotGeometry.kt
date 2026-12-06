package battleships.bot.core

import jd.mg.ships.tournament.api.Direction
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement

internal const val BOARD_SIZE = 10
internal val FLEET_SIZES: List<Int> = listOf(5, 4, 4, 3, 3, 3, 2, 2, 2, 2)

internal fun ShipPlacement.occupiedCells(): List<Position> = List(size) { offset ->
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
).filter { it.x in 0..<BOARD_SIZE && it.y in 0..<BOARD_SIZE }

private val placementsBySize = HashMap<Int, List<ShipPlacement>>()

internal fun allPlacements(size: Int): List<ShipPlacement> = synchronized(placementsBySize) {
    placementsBySize.getOrPut(size) {
        buildList {
            for (y in 0..<BOARD_SIZE) {
                for (x in 0..BOARD_SIZE - size) add(ShipPlacement(size, Position(x, y), Direction.HORIZONTAL))
            }
            for (y in 0..BOARD_SIZE - size) {
                for (x in 0..<BOARD_SIZE) add(ShipPlacement(size, Position(x, y), Direction.VERTICAL))
            }
        }
    }
}
