package battleships.cli

import battleships.engine.EndReason
import battleships.engine.GameConfig
import battleships.engine.GameEngine
import battleships.engine.GameResult
import battleships.engine.PlayerId
import battleships.log.GameLogWriter
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.LocalDateTime
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

/** Command-line entry point logic, separated from `main` so it can be tested. */
class Cli(
    private val out: PrintStream,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    /** Runs a command and returns the process exit code. Throws [UsageException] on bad input. */
    fun execute(args: Array<String>): Int {
        val first = args.firstOrNull()
        val (command, rest) = when {
            first == "--help" || first == "-h" -> "help" to emptyList()
            first == null || first.startsWith("--") -> "run" to args.toList()
            else -> first to args.drop(1)
        }
        return when (command) {
            "run" -> runGame(Options.parse(rest, RUN_OPTIONS))
            "simulate" -> simulate(Options.parse(rest, SIMULATE_OPTIONS))
            "benchmark" -> benchmark(Options.parse(rest, BENCHMARK_OPTIONS))

            "bots" -> {
                out.println("Bots:   ${BotRegistry.names.joinToString()}")
                out.println("Fleets: ${FleetRegistry.names.joinToString()}")
                0
            }

            "help" -> {
                out.println(USAGE)
                0
            }

            else -> throw UsageException("Unknown command '$command'")
        }
    }

    private fun runGame(options: Options): Int {
        val player1 = BotRegistry.requireKnown(options.string("player1") ?: DEFAULT_PLAYER_1)
        val player2 = BotRegistry.requireKnown(options.string("player2") ?: DEFAULT_PLAYER_2)
        val seed = options.long("seed") ?: Random.nextLong()
        val outDir = Path.of(options.string("out") ?: ".")
        val config = gameConfig(options)

        val seeds = Random(seed)
        val bot1 = BotRegistry.create(player1, Random(seeds.nextLong()))
        val bot2 = BotRegistry.create(player2, Random(seeds.nextLong()))
        val engineRandom = Random(seeds.nextLong())

        Files.createDirectories(outDir)
        val logFile = outDir.resolve(GameLogWriter.fileName(LocalDateTime.now(clock)))
        val result = Files.newBufferedWriter(logFile).use { writer ->
            GameEngine(config, engineRandom, GameLogWriter(writer, clock)).play(bot1, bot2)
        }

        out.println(describe(result, player1, player2))
        out.println("Seed: $seed (repeat with --seed $seed)")
        out.println("Log:  ${logFile.toAbsolutePath().normalize()}")
        return 0
    }

    private fun simulate(options: Options): Int {
        val player1 = BotRegistry.requireKnown(options.string("player1") ?: DEFAULT_PLAYER_1)
        val player2 = BotRegistry.requireKnown(options.string("player2") ?: DEFAULT_PLAYER_2)
        val games = options.int("games") ?: DEFAULT_GAMES
        if (games <= 0) throw UsageException("--games must be positive")
        val seed = options.long("seed") ?: Random.nextLong()
        val logDir = options.string("log-dir")?.let(Path::of)
        val parallelism = options.int("parallel") ?: 1
        if (parallelism <= 0) throw UsageException("--parallel must be positive")

        val report = Simulation(gameConfig(options), clock).run(player1, player2, games, seed, logDir, parallelism)
        out.println(report.format())
        logDir?.let { out.println("Logs: ${it.toAbsolutePath().normalize()}") }
        return 0
    }

    private fun benchmark(options: Options): Int {
        val shooters = options.list("shooters") ?: listOf(DEFAULT_PLAYER_1, DEFAULT_PLAYER_2)
        val fleets = options.list("fleets") ?: FleetRegistry.names.toList()
        for (shooter in shooters) BotRegistry.requireKnown(shooter)
        for (fleet in fleets) FleetRegistry.get(fleet)
        val games = options.int("games") ?: DEFAULT_GAMES
        if (games < 2) throw UsageException("--games must be at least 2")
        val seed = options.long("seed") ?: Random.nextLong()

        out.println(Benchmark().run(shooters, fleets, games, seed).format())
        return 0
    }

    private fun gameConfig(options: Options): GameConfig {
        val timeoutMs = options.long("timeout-ms") ?: DEFAULT_TIMEOUT_MS
        if (timeoutMs <= 0) throw UsageException("--timeout-ms must be positive")
        return GameConfig(moveTimeout = timeoutMs.milliseconds)
    }

    private fun describe(result: GameResult, player1: String, player2: String): String {
        val names = mapOf(PlayerId.PLAYER_1 to player1, PlayerId.PLAYER_2 to player2)
        val winner = result.winner
        val how = when (result.reason) {
            EndReason.FLEET_SUNK -> "sank the whole fleet"
            EndReason.INVALID_MOVES -> "opponent made too many invalid moves"
            EndReason.TIMEOUT -> "opponent exceeded the move time limit"
        }
        val shots = PlayerId.entries.joinToString { "${it.label} ${result.summary(it).shots}" }
        return "${winner.label.replaceFirstChar(Char::uppercase)} (${names[winner]}) won against " +
            "${winner.opponent.label} (${names[winner.opponent]}): $how. Shots: $shots."
    }

    companion object {
        /** The tournament bot (`PosteriorBot()` with its defaults); the game log is written from its side. */
        const val DEFAULT_PLAYER_1 = "posterior-mix"
        const val DEFAULT_PLAYER_2 = "probability"
        const val DEFAULT_GAMES = 1000
        const val DEFAULT_TIMEOUT_MS = 500L

        private val COMMON_OPTIONS = setOf("player1", "player2", "seed", "timeout-ms")
        private val RUN_OPTIONS = COMMON_OPTIONS + "out"
        private val SIMULATE_OPTIONS = COMMON_OPTIONS + setOf("games", "log-dir", "parallel")
        private val BENCHMARK_OPTIONS = setOf("shooters", "fleets", "games", "seed")

        val USAGE = """
            |Usage:
            |  run      [--player1 BOT] [--player2 BOT] [--seed N] [--out DIR] [--timeout-ms MS]
            |           Plays one game and writes ships-game-yyyyMMdd-HHmmss.log (default command).
            |  simulate [--games N] [--player1 BOT] [--player2 BOT] [--seed N] [--log-dir DIR] [--timeout-ms MS] [--parallel N]
            |           Plays N games (default $DEFAULT_GAMES) and prints statistics; --log-dir also writes every log;
            |           --parallel runs N games at once (same results; keep N well below the core count).
            |  benchmark [--shooters BOT,BOT] [--fleets FLEET,FLEET] [--games N] [--seed N]
            |           Measures shooting alone: shots each bot needs to sink fleets of each layout,
            |           on identical fleets for every bot, with 95% confidence intervals.
            |  bots     Lists available bots and fleet layouts.
            |
            |Defaults: player1=$DEFAULT_PLAYER_1, player2=$DEFAULT_PLAYER_2, timeout-ms=$DEFAULT_TIMEOUT_MS, random seed.
        """.trimMargin()
    }
}
