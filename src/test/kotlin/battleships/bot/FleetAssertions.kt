package battleships.bot

import battleships.engine.PlacementValidator
import battleships.engine.Rules
import jd.mg.ships.tournament.api.ShipPlacement
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Asserts that [fleet] holds exactly the ships of [Rules.FLEET_SIZES] and that the engine would have accepted
 * every ship when placed in list order. With [inFleetOrder], ship sizes must also follow [Rules.FLEET_SIZES].
 */
internal fun assertLegalFleet(fleet: List<ShipPlacement>, inFleetOrder: Boolean = false) {
    val sizes = fleet.map { it.size }
    if (inFleetOrder) {
        assertEquals(Rules.FLEET_SIZES, sizes, "ship sizes out of fleet order")
    } else {
        assertEquals(Rules.FLEET_SIZES.sorted(), sizes.sorted(), "fleet composition")
    }

    val remaining = Rules.FLEET_SIZES.toMutableList()
    fleet.forEachIndexed { index, ship ->
        val placed = fleet.take(index)
        assertNull(PlacementValidator.validate(placed, remaining, ship), "illegal $ship after $placed")
        remaining.remove(ship.size)
    }
}
