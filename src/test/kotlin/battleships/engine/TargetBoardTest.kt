package battleships.engine

import jd.mg.ships.tournament.api.Direction.HORIZONTAL
import jd.mg.ships.tournament.api.Direction.VERTICAL
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
import jd.mg.ships.tournament.api.ShotResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TargetBoardTest {
    private val destroyer = ShipPlacement(2, Position(0, 0), VERTICAL)
    private val cruiser = ShipPlacement(3, Position(5, 5), HORIZONTAL)
    private val board = TargetBoard(listOf(destroyer, cruiser))

    @Test
    fun `reports misses, hits and the sunk ship`() {
        assertEquals(Shot(Position(9, 9), ShotResult.MISS), board.receiveShot(Position(9, 9)))
        assertEquals(Shot(Position(0, 0), ShotResult.HIT), board.receiveShot(Position(0, 0)))
        assertEquals(Shot(Position(0, 1), ShotResult.SUNK, destroyer), board.receiveShot(Position(0, 1)))
    }

    @Test
    fun `fleet is sunk only after the last ship goes down`() {
        board.receiveShot(Position(0, 0))
        board.receiveShot(Position(0, 1))
        board.receiveShot(Position(5, 5))
        board.receiveShot(Position(6, 5))
        assertFalse(board.isFleetSunk)
        board.receiveShot(Position(7, 5))
        assertTrue(board.isFleetSunk)
    }
}
