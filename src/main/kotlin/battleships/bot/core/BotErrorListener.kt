package battleships.bot.core

/**
 * Hears about errors a bot recovered from by itself, e.g. a strategy that threw and was replaced by a
 * random shot, so the host program can log them. The bot cannot log on its own: it must be copyable
 * with the tournament API alone, without a logging library.
 */
fun interface BotErrorListener {
    /** [operation] is the bot call during which [error] was thrown; the bot has already recovered. */
    fun onRecoveredError(operation: String, error: Throwable)

    companion object {
        /** The tournament default: nobody listens. */
        val None = BotErrorListener { _, _ -> }
    }
}

/** Reports [error] without letting a failing listener turn a recovered error into an invalid move. */
internal fun BotErrorListener.reportSafely(operation: String, error: Throwable) {
    try {
        onRecoveredError(operation, error)
    } catch (_: RuntimeException) {
        // The listener is diagnostics only; the move must still be made.
    }
}
