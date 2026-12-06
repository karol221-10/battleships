package battleships.cli

import battleships.engine.GameConfig
import battleships.engine.GameEngine
import battleships.engine.GameListener
import battleships.engine.GameResult
import battleships.log.GameLogWriter
import jd.mg.ships.tournament.api.Bot
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import kotlin.random.Random

/** The seeds of one game. Each bot and the engine get their own [Random], so a run replays exactly with `--seed`. */
internal data class GameSeeds(val player1: Long, val player2: Long, val engine: Long) {
    companion object {
        /** Draws player 1's, player 2's and the engine's seed, in this order: changing it changes every seeded result. */
        fun draw(seeds: Random) = GameSeeds(player1 = seeds.nextLong(), player2 = seeds.nextLong(), engine = seeds.nextLong())
    }
}

/** Plays one game between two named bots and, if [logFile] is given, writes its game log there. */
internal fun playGame(
    player1: String,
    player2: String,
    seeds: GameSeeds,
    config: GameConfig,
    clock: Clock,
    logFile: Path? = null,
    botFactory: (String, Random) -> Bot = BotRegistry::create,
): GameResult {
    val bot1 = botFactory(player1, Random(seeds.player1))
    val bot2 = botFactory(player2, Random(seeds.player2))
    val engineRandom = Random(seeds.engine)
    if (logFile == null) return GameEngine(config, engineRandom, LoggingGameListener()).play(bot1, bot2)
    return Files.newBufferedWriter(logFile).use { writer ->
        val gameLog = GameLogWriter(writer, clock)
        val warnings = LoggingGameListener()
        val listener = GameListener { event ->
            gameLog.onEvent(event)
            warnings.onEvent(event)
        }
        GameEngine(config, engineRandom, listener).play(bot1, bot2)
    }
}
