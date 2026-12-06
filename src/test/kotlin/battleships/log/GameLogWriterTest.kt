package battleships.log

import battleships.bot.RandomBot
import battleships.bot.probability.ProbabilityBot
import battleships.engine.EndReason
import battleships.engine.GameEngine
import battleships.engine.GameEvent
import battleships.engine.GameResult
import battleships.engine.PlayerId
import battleships.engine.PlayerSummary
import jd.mg.ships.tournament.api.Direction.HORIZONTAL
import jd.mg.ships.tournament.api.Direction.VERTICAL
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
import jd.mg.ships.tournament.api.ShotResult
import java.io.StringWriter
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration

class GameLogWriterTest {
    private val clock = Clock.fixed(Instant.parse("2026-11-19T19:59:48.680Z"), ZoneOffset.UTC)

    @Test
    fun `writes events from player 1 perspective in the reference format`() {
        val ownShip = ShipPlacement(5, Position(9, 3), VERTICAL)
        val enemyShip = ShipPlacement(4, Position(4, 5), HORIZONTAL)
        val out = StringWriter()
        val writer = GameLogWriter(out, clock)

        writer.onEvent(GameEvent.ShipPlaced(PlayerId.PLAYER_1, ownShip))
        writer.onEvent(GameEvent.ShipPlaced(PlayerId.PLAYER_2, enemyShip))
        writer.onEvent(GameEvent.FirstShooterDrawn(PlayerId.PLAYER_1))
        writer.onEvent(GameEvent.ShotResolved(PlayerId.PLAYER_1, Shot(Position(0, 2), ShotResult.MISS)))
        writer.onEvent(GameEvent.InvalidMove(PlayerId.PLAYER_2, "ignored"))
        writer.onEvent(GameEvent.ShotResolved(PlayerId.PLAYER_2, Shot(Position(9, 4), ShotResult.HIT)))
        writer.onEvent(GameEvent.ShotResolved(PlayerId.PLAYER_1, Shot(Position(7, 5), ShotResult.SUNK, enemyShip)))
        writer.onEvent(
            GameEvent.GameFinished(
                GameResult(
                    winner = PlayerId.PLAYER_1,
                    reason = EndReason.FLEET_SUNK,
                    firstShooter = PlayerId.PLAYER_1,
                    players = mapOf(
                        PlayerId.PLAYER_1 to PlayerSummary(listOf(ownShip), 2, 0, Duration.ZERO),
                        PlayerId.PLAYER_2 to PlayerSummary(listOf(enemyShip), 1, 1, Duration.ZERO),
                    ),
                ),
            ),
        )

        val expected = """
            19:59:48.680 place-ship: size=5 pos=(9,3) dir=vertical
            19:59:48.680 shot: pos=(0,2) result=miss
            19:59:48.680 enemy-shot: pos=(9,4) result=hit
            19:59:48.680 shot: pos=(7,5) result=sunk ship-size=4
            19:59:48.680 game-over: result=win total-shots=2 enemy-total-shots=1
            19:59:48.680 enemy-ship: size=4 pos=(4,5) dir=horizontal
        """.trimIndent() + "\n"
        assertEquals(expected, out.toString())
    }

    @Test
    fun `file name follows the required pattern`() {
        val startedAt = LocalDateTime.of(2026, 11, 19, 19, 59, 48)
        assertEquals("ships-game-20261119-195948.log", GameLogWriter.fileName(startedAt))
        assertEquals("ships-game-20261119-195948-00042.log", GameLogWriter.fileName(startedAt, "00042"))
    }

    @Test
    fun `log of a real game is well-formed and consistent`() {
        val out = StringWriter()
        val result = GameEngine(random = Random(11), listener = GameLogWriter(out))
            .play(ProbabilityBot(Random(1)), RandomBot(Random(2)))
        val lines = out.toString().lines().filter { it.isNotEmpty() }

        val linePattern = Regex(
            """\d{2}:\d{2}:\d{2}\.\d{3} (""" +
                """(place-ship|enemy-ship): size=\d pos=\(\d,\d\) dir=(horizontal|vertical)""" +
                """|(shot|enemy-shot): pos=\(\d,\d\) result=(miss|hit|sunk ship-size=\d)""" +
                """|game-over: result=(win|loss) total-shots=\d+ enemy-total-shots=\d+)""",
        )
        for (line in lines) assertTrue(linePattern.matches(line), "malformed line: $line")

        val kinds = lines.map { it.substringAfter(' ').substringBefore(':') }
        assertEquals(List(10) { "place-ship" }, kinds.take(10))
        assertEquals(List(10) { "enemy-ship" }, kinds.takeLast(10))
        assertEquals("game-over", kinds[kinds.size - 11])
        assertEquals(result.summary(PlayerId.PLAYER_1).shots, kinds.count { it == "shot" })
        assertEquals(result.summary(PlayerId.PLAYER_2).shots, kinds.count { it == "enemy-shot" })
        val outcome = if (result.winner == PlayerId.PLAYER_1) "win" else "loss"
        assertTrue(lines[lines.size - 11].contains("result=$outcome"))
    }
}
