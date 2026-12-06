package battleships.engine

import jd.mg.ships.tournament.api.ShipPlacement

/** Checks a single ship placement against the ships a player has already placed. */
object PlacementValidator {

    /** Returns `null` when [candidate] is a legal next ship, otherwise a human-readable reason. */
    fun validate(fleet: List<ShipPlacement>, remainingSizes: List<Int>, candidate: ShipPlacement): String? {
        if (candidate.size !in remainingSizes) {
            return "ship size ${candidate.size} is not among the remaining sizes $remainingSizes"
        }
        val cells = candidate.occupiedCells()
        if (!cells.all(Rules::isOnBoard)) {
            return "ship ${candidate.describe()} does not fit on the board"
        }
        val occupied = fleet.flatMapTo(HashSet()) { it.occupiedCells() }
        if (cells.any { it in occupied }) {
            return "ship ${candidate.describe()} overlaps another ship"
        }
        if (cells.any { cell -> cell.orthogonalNeighbours().any { it in occupied } }) {
            return "ship ${candidate.describe()} shares an edge with another ship"
        }
        return null
    }
}
