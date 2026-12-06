package battleships.cli

import battleships.engine.EndReason
import battleships.engine.GameConfig
import battleships.engine.GameEngine
import battleships.engine.GameResult
import battleships.engine.PlayerId
import battleships.log.GameLogWriter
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
        val seeds = Random(seed)
        val gameSeeds = List(games) {
            GameSeeds(player1 = seeds.nextLong(), player2 = seeds.nextLong(), engine = seeds.nextLong())
        }
        val batchStartedAt = LocalDateTime.now(clock)
        logDir?.let { Files.createDirectories(it) }

        val playGame = { index: Int ->
            val gameSeed = gameSeeds[index]
            val bot1 = BotRegistry.create(player1Bot, Random(gameSeed.player1))
            val bot2 = BotRegistry.create(player2Bot, Random(gameSeed.player2))
            val engineRandom = Random(gameSeed.engine)
            if (logDir == null) {
                GameEngine(config, engineRandom).play(bot1, bot2)
            } else {
                val file = logDir.resolve(GameLogWriter.fileName(batchStartedAt, "%05d".format(index + 1)))
                Files.newBufferedWriter(file).use { writer ->
                    GameEngine(config, engineRandom, GameLogWriter(writer, clock)).play(bot1, bot2)
                }
            }
        }
        val results = if (parallelism == 1) {
            List(games, playGame)
        } else {
            val pool = Executors.newFixedThreadPool(parallelism)
            try {
                (0..<games).map { index -> pool.submit(Callable { playGame(index) }) }.map { it.get() }
            } finally {
                pool.shutdownNow()
            }
        }

        val stats = mapOf(
            PlayerId.PLAYER_1 to PlayerStats(player1Bot),
            PlayerId.PLAYER_2 to PlayerStats(player2Bot),
        )
        for (result in results) {
            for ((id, playerStats) in stats) playerStats.record(id, result)
        }
        return SimulationReport(games, seed, stats.mapValues { it.value.toReport() })
    }

    private class GameSeeds(val player1: Long, val player2: Long, val engine: Long)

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
