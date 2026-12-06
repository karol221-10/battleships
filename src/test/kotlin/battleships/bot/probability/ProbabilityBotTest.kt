package battleships.bot.probability

import battleships.bot.RandomBot
import battleships.engine.EndReason
import battleships.engine.GameEngine
import battleships.engine.PlayerId
import battleships.engine.Rules
import battleships.engine.occupiedCells
import jd.mg.ships.tournament.api.Direction.HORIZONTAL
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
import jd.mg.ships.tournament.api.ShotResult
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class ProbabilityBotTest {
    private val bot = ProbabilityBot(Random(1))
    private val fired = mutableSetOf<Position>()

    private fun report(position: Position, result: ShotResult, sunk: ShipPlacement? = null) {
        fired += position
        bot.onShotResult(Shot(position, result, sunk))
    }

    private fun sink(ship: ShipPlacement) {
        ship.occupiedCells().dropLast(1).forEach { report(it, ShotResult.HIT) }
        report(ship.occupiedCells().last(), ShotResult.SUNK, ship)
    }

    private fun nextShot(available: List<Position> = Rules.ALL_POSITIONS.filter { it !in fired }) =
        bot.chooseShot(available)

    @Test
    fun `after a single hit shoots an edge neighbour`() {
        report(Position(5, 5), ShotResult.HIT)
        val shot = nextShot()
        assertTrue(shot in setOf(Position(4, 5), Position(6, 5), Position(5, 4), Position(5, 6)), "got $shot")
    }

    @Test
    fun `extends a line of hits along its axis`() {
        report(Position(5, 5), ShotResult.HIT)
        report(Position(5, 6), ShotResult.HIT)
        val shot = nextShot()
        assertTrue(shot in setOf(Position(5, 4), Position(5, 7)), "got $shot")
    }

    @Test
    fun `never shoots next to a sunk ship while other cells remain`() {
        sink(ShipPlacement(3, Position(4, 4), HORIZONTAL))
        val zone = setOf(Position(3, 4), Position(7, 4)) + (4..6).flatMap { listOf(Position(it, 3), Position(it, 5)) }
        repeat(50) { assertTrue(nextShot() !in zone) }
    }

    @Test
    fun `endgame uses exact joint probabilities`() {
        val sunkShips = listOf(
            ShipPlacement(5, Position(0, 0), HORIZONTAL),
            ShipPlacement(4, Position(6, 0), HORIZONTAL),
            ShipPlacement(4, Position(0, 2), HORIZONTAL),
            ShipPlacement(3, Position(5, 2), HORIZONTAL),
            ShipPlacement(3, Position(0, 4), HORIZONTAL),
            ShipPlacement(3, Position(4, 4), HORIZONTAL),
            ShipPlacement(2, Position(8, 4), HORIZONTAL),
            ShipPlacement(2, Position(0, 6), HORIZONTAL),
        )
        for (ship in sunkShips) sink(ship)
        val strip = (0..4).map { Position(it, 9) }
        Rules.ALL_POSITIONS.filter { it !in fired && it !in strip }.forEach { report(it, ShotResult.MISS) }

        repeat(50) { assertTrue(nextShot(strip) != Position(2, 9)) }
    }

    @Test
    fun `only ever picks an available position`() {
        val available = listOf(Position(9, 9), Position(0, 0))
        repeat(20) { assertTrue(nextShot(available) in available) }
    }

    @Test
    fun `plays complete games quickly and without invalid moves`() {
        repeat(30) { seed ->
            val result = GameEngine(random = Random(seed)).play(ProbabilityBot(Random(seed)), RandomBot(Random(-seed)))
            val summary = result.summary(PlayerId.PLAYER_1)
            assertEquals(EndReason.FLEET_SUNK, result.reason)
            assertEquals(0, summary.invalidMoves)
            assertTrue(summary.longestMove < 400.milliseconds, "slow move: ${summary.longestMove}")
        }
    }
}
