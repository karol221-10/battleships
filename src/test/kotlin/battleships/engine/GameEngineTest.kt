package battleships.engine

import battleships.bot.RandomBot
import battleships.bot.probability.ProbabilityBot
import jd.mg.ships.tournament.api.Bot
import jd.mg.ships.tournament.api.Direction
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class GameEngineTest {

    private class Recorder : GameListener {
        val events = mutableListOf<GameEvent>()
        override fun onEvent(event: GameEvent) {
            events += event
        }

        inline fun <reified T : GameEvent> ofType(): List<T> = events.filterIsInstance<T>()
    }

    private open class Delegating(private val delegate: Bot = RandomBot(Random(7))) : Bot {
        override fun placeShip(ownFleet: List<ShipPlacement>, remainingShipSizes: List<Int>) =
            delegate.placeShip(ownFleet, remainingShipSizes)

        override fun chooseShot(availablePositions: List<Position>) = delegate.chooseShot(availablePositions)
        override fun onShotResult(shot: Shot) = delegate.onShotResult(shot)
    }

    private fun play(player1: Bot, player2: Bot, recorder: Recorder = Recorder(), seed: Int = 1) =
        GameEngine(GameConfig(moveTimeout = 200.milliseconds), Random(seed), recorder).play(player1, player2)

    @Test
    fun `game between well-behaved bots ends with a sunk fleet`() {
        repeat(20) { seed ->
            val recorder = Recorder()
            val result = play(ProbabilityBot(Random(seed)), RandomBot(Random(seed + 100)), recorder, seed)

            assertEquals(EndReason.FLEET_SUNK, result.reason)
            val shots = recorder.ofType<GameEvent.ShotResolved>()
            assertEquals(result.firstShooter, shots.first().shooter)
            shots.zipWithNext().forEach { (a, b) -> assertTrue(a.shooter != b.shooter, "turns must alternate") }
            assertEquals(result.winner, shots.last().shooter)
            for (id in PlayerId.entries) {
                assertEquals(shots.count { it.shooter == id }, result.summary(id).shots)
                assertEquals(Rules.FLEET_SIZES.size, result.summary(id).fleet.size)
                assertEquals(0, result.summary(id).invalidMoves)
            }
            assertEquals(Rules.FLEET_SIZES.size, shots.count { it.shooter == result.winner && it.shot.sunkShip != null })
        }
    }

    @Test
    fun `every placement and shot is reported before the result`() {
        val recorder = Recorder()
        play(RandomBot(Random(1)), RandomBot(Random(2)), recorder)

        assertEquals(2 * Rules.FLEET_SIZES.size, recorder.ofType<GameEvent.ShipPlaced>().size)
        assertTrue(recorder.events.last() is GameEvent.GameFinished)
        val firstShot = recorder.events.indexOfFirst { it is GameEvent.ShotResolved }
        val lastPlacement = recorder.events.indexOfLast { it is GameEvent.ShipPlaced }
        assertTrue(lastPlacement < firstShot, "both fleets are placed before the first shot")
    }

    @Test
    fun `three invalid shots in a row lose the game`() {
        val cheater = object : Delegating() {
            override fun chooseShot(availablePositions: List<Position>) = Position(-1, 0)
        }
        val result = play(cheater, RandomBot(Random(3)))

        assertEquals(PlayerId.PLAYER_2, result.winner)
        assertEquals(EndReason.INVALID_MOVES, result.reason)
        assertEquals(3, result.summary(PlayerId.PLAYER_1).invalidMoves)
    }

    @Test
    fun `shooting the same position twice is invalid`() {
        val stubborn = object : Delegating() {
            override fun chooseShot(availablePositions: List<Position>) = Position(0, 0)
        }
        val recorder = Recorder()
        val result = play(stubborn, RandomBot(Random(3)), recorder)

        assertEquals(EndReason.INVALID_MOVES, result.reason)
        assertEquals(1, recorder.ofType<GameEvent.ShotResolved>().count { it.shooter == PlayerId.PLAYER_1 })
    }

    @Test
    fun `a valid move resets the invalid move streak`() {
        val flaky = object : Delegating() {
            private var calls = 0
            override fun chooseShot(availablePositions: List<Position>): Position =
                if (++calls % 3 == 0) availablePositions.first() else Position(10, 10)
        }
        val result = play(flaky, RandomBot(Random(4)))

        assertEquals(EndReason.FLEET_SUNK, result.reason)
        assertTrue(result.summary(PlayerId.PLAYER_1).invalidMoves > 0)
    }

    @Test
    fun `invalid placement is retried by the same bot`() {
        val clumsy = object : Delegating() {
            private var first = true
            override fun placeShip(ownFleet: List<ShipPlacement>, remainingShipSizes: List<Int>): ShipPlacement {
                if (first) {
                    first = false
                    return ShipPlacement(5, Position(8, 0), Direction.HORIZONTAL)
                }
                return super.placeShip(ownFleet, remainingShipSizes)
            }
        }
        val recorder = Recorder()
        val result = play(clumsy, RandomBot(Random(5)), recorder)

        assertEquals(EndReason.FLEET_SUNK, result.reason)
        assertEquals(1, recorder.ofType<GameEvent.InvalidMove>().count { it.player == PlayerId.PLAYER_1 })
        assertEquals(Rules.FLEET_SIZES.size, result.summary(PlayerId.PLAYER_1).fleet.size)
    }

    @Test
    fun `exceptions count as invalid moves`() {
        val broken = object : Delegating() {
            override fun placeShip(ownFleet: List<ShipPlacement>, remainingShipSizes: List<Int>): ShipPlacement =
                error("boom")
        }
        val result = play(RandomBot(Random(6)), broken)

        assertEquals(PlayerId.PLAYER_1, result.winner)
        assertEquals(EndReason.INVALID_MOVES, result.reason)
        assertEquals(null, result.firstShooter)
    }

    @Test
    fun `a null answer counts as an invalid move`() {
        val nullShooter = object : Delegating() {
            // A bot compiled from Java can return null; an erased cast lets Kotlin do the same.
            @Suppress("UNCHECKED_CAST")
            private fun <T> javaNull(): T = null as T

            override fun chooseShot(availablePositions: List<Position>): Position = javaNull()
        }
        val result = play(nullShooter, RandomBot(Random(9)))

        assertEquals(PlayerId.PLAYER_2, result.winner)
        assertEquals(EndReason.INVALID_MOVES, result.reason)
        assertEquals(3, result.summary(PlayerId.PLAYER_1).invalidMoves)
    }

    @Test
    fun `exceeding the time limit loses immediately`() {
        val slow = object : Delegating() {
            override fun chooseShot(availablePositions: List<Position>): Position {
                Thread.sleep(1_000)
                return availablePositions.first()
            }
        }
        val result = GameEngine(GameConfig(moveTimeout = 50.milliseconds), Random(1))
            .play(RandomBot(Random(8)), slow)

        assertEquals(PlayerId.PLAYER_1, result.winner)
        assertEquals(EndReason.TIMEOUT, result.reason)
        assertTrue(result.summary(PlayerId.PLAYER_2).longestMove >= 50.milliseconds)
    }

    @Test
    fun `first shooter is drawn at random`() {
        val firstShooters = (1..40).map { seed -> play(RandomBot(Random(seed)), RandomBot(Random(-seed)), seed = seed).firstShooter }
        assertTrue(PlayerId.PLAYER_1 in firstShooters && PlayerId.PLAYER_2 in firstShooters)
    }
}
