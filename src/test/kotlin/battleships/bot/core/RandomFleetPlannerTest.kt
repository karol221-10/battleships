package battleships.bot.core

import battleships.bot.assertLegalFleet
import battleships.engine.Rules
import jd.mg.ships.tournament.api.Direction
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class RandomFleetPlannerTest {

    /** Lets [planner] complete the fleet, checking that the result is legal. */
    private fun placeFleet(planner: RandomFleetPlanner, initial: List<ShipPlacement> = emptyList()): List<ShipPlacement> {
        val fleet = initial.toMutableList()
        val remaining = Rules.FLEET_SIZES.toMutableList().apply { for (ship in initial) remove(ship.size) }
        while (remaining.isNotEmpty()) {
            val ship = planner.nextShip(fleet.toList(), remaining.toList())
            fleet += ship
            remaining.remove(ship.size)
        }
        assertLegalFleet(fleet)
        return fleet
    }

    @Test
    fun `always produces a complete legal fleet`() {
        repeat(500) { seed -> placeFleet(RandomFleetPlanner(Random(seed))) }
    }

    @Test
    fun `replans around ships it did not choose`() {
        val imposed = listOf(
            ShipPlacement(5, Position(0, 0), Direction.HORIZONTAL),
            ShipPlacement(4, Position(9, 0), Direction.VERTICAL),
        )
        repeat(50) { seed ->
            val planner = RandomFleetPlanner(Random(seed))
            planner.nextShip(emptyList(), Rules.FLEET_SIZES)
            placeFleet(planner, imposed)
        }
    }

    @Test
    fun `layouts differ between seeds`() {
        val layouts = (0..<20).map { placeFleet(RandomFleetPlanner(Random(it))).toSet() }.toSet()
        assertEquals(20, layouts.size)
    }
}
