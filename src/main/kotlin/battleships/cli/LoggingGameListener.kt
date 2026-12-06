package battleships.cli

import battleships.engine.EndReason
import battleships.engine.GameEvent
import battleships.engine.GameListener
import java.io.PrintStream

/**
 * Reports what went wrong in a game to [err]: invalid moves (with the bot's stack trace if it threw)
 * and forfeits. Lives in `cli` so that the engine only emits events and decides nothing about output.
 */
internal class LoggingGameListener(private val err: PrintStream = System.err) : GameListener {
    override fun onEvent(event: GameEvent) {
        when (event) {
            is GameEvent.InvalidMove -> err.warn("invalid move by ${event.player.label}: ${event.reason}", event.cause)

            is GameEvent.GameFinished -> if (event.result.reason != EndReason.FLEET_SUNK) {
                err.warn("${event.result.winner.opponent.label} lost by forfeit: ${event.result.reason}")
            }

            is GameEvent.ShipPlaced, is GameEvent.FirstShooterDrawn, is GameEvent.ShotResolved -> Unit
        }
    }
}

/** One `print` call per warning, so warnings from games played in parallel do not interleave. */
internal fun PrintStream.warn(message: String, cause: Throwable? = null) {
    print(
        buildString {
            appendLine("Warning: $message")
            cause?.let { append(it.stackTraceToString()) }
        },
    )
}
