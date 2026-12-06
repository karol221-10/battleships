package battleships.cli

import battleships.engine.EndReason
import battleships.engine.GameConfig
import battleships.engine.GameResult
import battleships.engine.PlayerId
import battleships.log.GameLogWriter
import jd.mg.ships.tournament.api.Bot
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.LocalDateTime
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.DurationUnit

/** Plays a series of games between two registered bots and aggregates the outcome. */
class Simulation(
    private val config: GameConfig = GameConfig(),
    private val clock: Clock = Clock.systemDefaultZone(),
    private val botFactory: (String, Random) -> Bot = BotRegistry::create,
) {
    /**
     * Plays [games] games, up to [parallelism] at a time. Every game's seeds are drawn up front, so the
     * outcome does not depend on [parallelism]. Keep it well below the number of cores, or bots compete
     * for CPU and move times (and the time limit) stop reflecting a real game.
     */
    fun run(
        player1Bot: String,
        player2Bot: String,
        games: Int,
        seed: Long,
        logDir: Path? = null,
        parallelism: Int = 1,
    ): SimulationReport {
        require(games > 0) { "games must be positive" }
        require(parallelism > 0) { "parallelism must be positive" }
        val gameSeeds = drawSeeds(games, seed)
        val logFile = logFileNamer(logDir)
        val results = playAll(games, parallelism) { index ->
            try {
                playGame(player1Bot, player2Bot, gameSeeds[index], config, clock, logFile?.invoke(index), botFactory)
            } catch (e: Exception) {
                // Main logs it; the context here is what makes the failed game reproducible.
                throw IllegalStateException("Game ${index + 1} of $games failed (simulation seed $seed, ${gameSeeds[index]})", e)
            }
        }
        return SimulationReport(games, seed, aggregate(results, player1Bot, player2Bot))
    }

    private fun drawSeeds(games: Int, seed: Long): List<GameSeeds> {
        val seeds = Random(seed)
        return List(games) { GameSeeds.draw(seeds) }
    }

    /** All logs of one run share its start time and differ by game number, so they sort in game order. */
    private fun logFileNamer(logDir: Path?): ((Int) -> Path)? {
        if (logDir == null) return null
        val batchStartedAt = LocalDateTime.now(clock)
        Files.createDirectories(logDir)
        return { index -> logDir.resolve(GameLogWriter.fileName(batchStartedAt, "%05d".format(index + 1))) }
    }

    private fun playAll(games: Int, parallelism: Int, play: (Int) -> GameResult): List<GameResult> {
        if (parallelism == 1) return List(games, play)
        val pool = Executors.newFixedThreadPool(parallelism)
        try {
            return (0..<games).map { index -> pool.submit(Callable { play(index) }) }.map { it.get() }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun aggregate(results: List<GameResult>, player1Bot: String, player2Bot: String): Map<PlayerId, PlayerReport> {
        val stats = mapOf(
            PlayerId.PLAYER_1 to PlayerStats(player1Bot),
            PlayerId.PLAYER_2 to PlayerStats(player2Bot),
        )
        for (result in results) {
            for ((id, playerStats) in stats) playerStats.record(id, result)
        }
        return stats.mapValues { it.value.toReport() }
    }

    private class PlayerStats(val bot: String) {
        var wins = 0
        val shotsPerWin = mutableListOf<Int>()
        val forfeits = mutableMapOf<EndReason, Int>()
        var invalidMoves = 0
        var longestMove = Duration.ZERO

        fun record(id: PlayerId, result: GameResult) {
            val summary = result.summary(id)
            invalidMoves += summary.invalidMoves
            if (summary.longestMove > longestMove) longestMove = summary.longestMove
            when {
                result.winner == id -> {
                    wins++
                    if (result.reason == EndReason.FLEET_SUNK) shotsPerWin += summary.shots
                }

                result.reason != EndReason.FLEET_SUNK -> forfeits.merge(result.reason, 1, Int::plus)
            }
        }

        fun toReport() = PlayerReport(bot, wins, shotsPerWin.sorted(), forfeits.toMap(), invalidMoves, longestMove)
    }
}

data class PlayerReport(
    val bot: String,
    val wins: Int,
    /** Shots the player needed to sink the enemy fleet, one entry per game won that way, ascending. */
    val shotsPerWin: List<Int>,
    /** Games lost by forfeit, by reason. */
    val forfeits: Map<EndReason, Int>,
    val invalidMoves: Int,
    val longestMove: Duration,
)

data class SimulationReport(
    val games: Int,
    val seed: Long,
    val players: Map<PlayerId, PlayerReport>,
) {
    fun format(): String {
        val p1 = players.getValue(PlayerId.PLAYER_1)
        val p2 = players.getValue(PlayerId.PLAYER_2)
        val rows = listOf(
            "bot" to { r: PlayerReport -> r.bot },
            "wins" to { r: PlayerReport -> "${r.wins} (${percent(r.wins)})" },
            "shots per win: mean" to { r: PlayerReport -> r.shotsPerWin.meanOrDash() },
            "shots per win: median" to { r: PlayerReport -> r.shotsPerWin.medianOrDash() },
            "shots per win: min-max" to { r: PlayerReport ->
                if (r.shotsPerWin.isEmpty()) "-" else "${r.shotsPerWin.first()}-${r.shotsPerWin.last()}"
            },
            "lost by invalid moves" to { r: PlayerReport -> "${r.forfeits[EndReason.INVALID_MOVES] ?: 0}" },
            "lost by timeout" to { r: PlayerReport -> "${r.forfeits[EndReason.TIMEOUT] ?: 0}" },
            "invalid moves (all games)" to { r: PlayerReport -> "${r.invalidMoves}" },
            "longest move" to { r: PlayerReport ->
                String.format(Locale.ROOT, "%.1f ms", r.longestMove.toDouble(DurationUnit.MILLISECONDS))
            },
        )
        return buildString {
            appendLine("Simulated $games games, seed $seed (repeat with --seed $seed)")
            appendLine()
            appendLine(String.format(Locale.ROOT, "%-27s %-16s %-16s", "", "player 1", "player 2"))
            for ((label, value) in rows) {
                appendLine(String.format(Locale.ROOT, "%-27s %-16s %-16s", label, value(p1), value(p2)))
            }
        }.trimEnd()
    }

    private fun percent(count: Int) = String.format(Locale.ROOT, "%.1f%%", 100.0 * count / games)

    private fun List<Int>.meanOrDash() =
        if (isEmpty()) "-" else String.format(Locale.ROOT, "%.2f", average())

    private fun List<Int>.medianOrDash() = when {
        isEmpty() -> "-"
        size % 2 == 1 -> "${this[size / 2]}"
        else -> String.format(Locale.ROOT, "%.1f", (this[size / 2 - 1] + this[size / 2]) / 2.0)
    }
}
