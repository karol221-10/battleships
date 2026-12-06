package battleships.engine

import jd.mg.ships.tournament.api.Bot
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

internal sealed interface BotCall<out T> {
    data class Completed<T>(val value: T) : BotCall<T>
    data class Failed(val error: Throwable) : BotCall<Nothing>
    data object TimedOut : BotCall<Nothing>
}

internal class GuardedBot(
    private val bot: Bot,
    private val timeout: Duration,
    threadName: String,
) : AutoCloseable {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread(task, threadName).apply { isDaemon = true }
    }

    private var _longestCall: Duration = Duration.ZERO

    val longestCall: Duration
        @Synchronized get() = _longestCall

    fun <T> call(action: Bot.() -> T): BotCall<T> {
        val future = executor.submit(
            Callable {
                val started = System.nanoTime()
                try {
                    bot.action()
                } finally {
                    record((System.nanoTime() - started).nanoseconds)
                }
            },
        )
        return try {
            BotCall.Completed(future.get(timeout.inWholeNanoseconds, TimeUnit.NANOSECONDS))
        } catch (_: TimeoutException) {
            future.cancel(true)
            record(timeout)
            BotCall.TimedOut
        } catch (e: ExecutionException) {
            BotCall.Failed(e.cause ?: e)
        }
    }

    @Synchronized
    private fun record(elapsed: Duration) {
        if (elapsed > _longestCall) _longestCall = elapsed
    }

    override fun close() {
        executor.shutdownNow()
    }
}
