package battleships.engine

import jd.mg.ships.tournament.api.Direction.HORIZONTAL
import jd.mg.ships.tournament.api.Direction.VERTICAL
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PlacementValidatorTest {
    private val existing = listOf(ShipPlacement(3, Position(2, 2), HORIZONTAL))
    private val sizes = listOf(4, 2)

    private fun validate(candidate: ShipPlacement) = PlacementValidator.validate(existing, sizes, candidate)

    @Test
    fun `accepts a ship that fits and keeps its distance`() {
        assertNull(validate(ShipPlacement(4, Position(0, 5), HORIZONTAL)))
    }

    @Test
    fun `accepts ships touching only at corners`() {
        assertNull(validate(ShipPlacement(2, Position(5, 3), VERTICAL)))
        assertNull(validate(ShipPlacement(2, Position(0, 0), HORIZONTAL)))
    }

    @Test
    fun `accepts a ship ending on the last row and column`() {
        assertNull(validate(ShipPlacement(4, Position(6, 9), HORIZONTAL)))
        assertNull(validate(ShipPlacement(4, Position(9, 6), VERTICAL)))
    }

    @Test
    fun `rejects a size that is not remaining`() {
        assertNotNull(validate(ShipPlacement(5, Position(0, 5), HORIZONTAL)))
    }

    @Test
    fun `rejects a ship sticking out of the board`() {
        assertNotNull(validate(ShipPlacement(4, Position(7, 9), HORIZONTAL)))
        assertNotNull(validate(ShipPlacement(4, Position(9, 7), VERTICAL)))
        assertNotNull(validate(ShipPlacement(2, Position(-1, 0), HORIZONTAL)))
    }

    @Test
    fun `rejects overlapping ships`() {
        assertNotNull(validate(ShipPlacement(4, Position(3, 0), VERTICAL)))
    }

    @Test
    fun `rejects ships sharing an edge`() {
        assertNotNull(validate(ShipPlacement(2, Position(5, 2), HORIZONTAL)))
        assertNotNull(validate(ShipPlacement(4, Position(1, 3), HORIZONTAL)))
    }
}
