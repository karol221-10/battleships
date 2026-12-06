package battleships.cli

import battleships.bot.core.BotErrorListener
import java.io.PrintStream

/** Reports errors the bot named [bot] recovered from by itself; the game sees only its fallback move. */
internal class LoggingBotErrorListener(
    private val bot: String,
    private val err: PrintStream = System.err,
) : BotErrorListener {
    override fun onRecoveredError(operation: String, error: Throwable) {
        err.warn("bot $bot recovered from an error in $operation and fell back to a simpler move", error)
    }
}
