package battleships.engine

import battleships.bot.RandomBot
import battleships.bot.core.SequentialFleetGenerator
import jd.mg.ships.tournament.api.Bot
import jd.mg.ships.tournament.api.Direction
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SoloGameTest {
    private val fleet = SequentialFleetGenerator.generate(Random(1))

    @Test
    fun `scanning row by row needs exactly as many shots as the last ship cell index`() {
        val scanner = object : Bot {
            override fun placeShip(ownFleet: List<ShipPlacement>, remainingShipSizes: List<Int>) = error("unused")
            override fun chooseShot(availablePositions: List<Position>) = availablePositions.first()
        }
        val lastShipCell = fleet.flatMap { it.occupiedCells() }.maxOf { it.y * Rules.BOARD_SIZE + it.x }
        assertEquals(lastShipCell + 1, SoloGame.shotsToSink(scanner, fleet))
    }

    @Test
    fun `random shooter eventually sinks the fleet`() {
        val shots = SoloGame.shotsToSink(RandomBot(Random(2)), fleet)
        assertTrue(shots in Rules.FLEET_SIZES.sum()..Rules.BOARD_SIZE * Rules.BOARD_SIZE)
    }

    @Test
    fun `rejects invalid shots and illegal fleets`() {
        val repeater = object : Bot {
            override fun placeShip(ownFleet: List<ShipPlacement>, remainingShipSizes: List<Int>) = error("unused")
            override fun chooseShot(availablePositions: List<Position>) = Position(0, 0)
        }
        assertFailsWith<IllegalStateException> { SoloGame.shotsToSink(repeater, fleet) }

        val overlapping = listOf(
            ShipPlacement(2, Position(0, 0), Direction.HORIZONTAL),
            ShipPlacement(2, Position(1, 0), Direction.VERTICAL),
        )
        assertFailsWith<IllegalArgumentException> { SoloGame.shotsToSink(RandomBot(), overlapping) }
    }
}
