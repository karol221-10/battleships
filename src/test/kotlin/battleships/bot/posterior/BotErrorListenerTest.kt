package battleships.bot.posterior

import battleships.bot.core.BotErrorListener
import jd.mg.ships.tournament.api.Direction.HORIZONTAL
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
import jd.mg.ships.tournament.api.ShotResult
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BotErrorListenerTest {
    private val available = List(100) { Position(it % 10, it / 10) }

    /** Five sunk ships of size 2 in a fleet that has four: the posterior sampler cannot assign them to slots and throws. */
    private fun PosteriorBot.feedImpossibleSinkings() {
        listOf(Position(0, 0), Position(3, 0), Position(6, 0), Position(0, 3), Position(3, 3)).forEach { start ->
            onShotResult(Shot(start, ShotResult.SUNK, ShipPlacement(2, start, HORIZONTAL)))
        }
    }

    @Test
    fun `a recovered error reaches the listener and the bot still shoots`() {
        val reported = mutableListOf<Pair<String, Throwable>>()
        val bot = PosteriorBot(Random(1), errorListener = { operation, error -> reported += operation to error })
        bot.feedImpossibleSinkings()

        val shot = bot.chooseShot(available)

        assertTrue(shot in available)
        assertEquals("chooseShot", reported.single().first)
        assertIs<IndexOutOfBoundsException>(reported.single().second)
    }

    @Test
    fun `a throwing listener does not break the move`() {
        val bot = PosteriorBot(Random(1), errorListener = BotErrorListener { _, _ -> error("listener failed") })
        bot.feedImpossibleSinkings()

        assertTrue(bot.chooseShot(available) in available)
    }
}
