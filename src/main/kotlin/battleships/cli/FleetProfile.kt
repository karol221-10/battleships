package battleships.cli

import battleships.engine.Rules
import battleships.engine.occupiedCells
import jd.mg.ships.tournament.api.ShipPlacement
import kotlin.math.min

/** Share of cells occupied by ships, by distance from the board edge. Describes a fleet layout in benchmark reports. */
data class FleetProfile(val edge: Double, val secondRing: Double, val inner: Double) {
    companion object {
        fun of(layouts: List<List<ShipPlacement>>): FleetProfile {
            val occupied = DoubleArray(3)
            val cellsPerBand = IntArray(3)
            for (y in 0..<Rules.BOARD_SIZE) {
                for (x in 0..<Rules.BOARD_SIZE) cellsPerBand[band(x, y)]++
            }
            for (layout in layouts) {
                for (cell in layout.flatMap { it.occupiedCells() }) occupied[band(cell.x, cell.y)]++
            }
            val share = { band: Int -> occupied[band] / (cellsPerBand[band].toDouble() * layouts.size) }
            return FleetProfile(share(0), share(1), share(2))
        }

        private fun band(x: Int, y: Int): Int =
            min(min(x, y), min(Rules.BOARD_SIZE - 1 - x, Rules.BOARD_SIZE - 1 - y)).coerceAtMost(2)
    }
}
