package battleships.cli

import battleships.bot.core.FleetGenerator
import battleships.bot.core.SequentialFleetGenerator
import battleships.bot.core.UniformFleetGenerator
import battleships.engine.SoloGame
import java.util.Locale
import kotlin.math.sqrt
import kotlin.random.Random

/** Fleet layouts selectable from the command line. */
object FleetRegistry {
    private val generators: Map<String, FleetGenerator> = linkedMapOf(
        "uniform" to UniformFleetGenerator(),
        "sequential" to SequentialFleetGenerator,
        "planner" to PlannerFleetGenerator,
    )

    val names: Set<String> get() = generators.keys

    fun get(name: String): FleetGenerator =
        generators[name] ?: throw UsageException("Unknown fleet '$name'. Available fleets: ${names.joinToString()}")
}

/**
 * Shooting benchmark: every shooter fires at the same fleets (common random numbers), so differences
 * between shooters are measured on identical layouts and pairwise comparisons are precise.
 */
class Benchmark {

    fun run(shooters: List<String>, fleets: List<String>, games: Int, seed: Long): BenchmarkReport {
        require(games > 1) { "games must be at least 2" }
        require(shooters.isNotEmpty() && fleets.isNotEmpty()) { "need at least one shooter and one fleet" }
        for (shooter in shooters) BotRegistry.requireKnown(shooter)
        val seeds = Random(seed)
        val fleetSeeds = LongArray(games) { seeds.nextLong() }
        val shooterSeeds = LongArray(games) { seeds.nextLong() }

        val columns = fleets.map { fleetName ->
            val generator = FleetRegistry.get(fleetName)
            val layouts = parallelMap(games) { generator.generate(Random(fleetSeeds[it])) }
            val shots = shooters.associateWith { shooter ->
                parallelMap(games) { SoloGame.shotsToSink(BotRegistry.create(shooter, Random(shooterSeeds[it])), layouts[it]) }
            }
            FleetColumn(fleetName, FleetProfile.of(layouts), shots)
        }
        return BenchmarkReport(games, seed, shooters, columns)
    }

    private fun <T> parallelMap(count: Int, task: (Int) -> T): List<T> =
        (0..<count).toList().parallelStream().map(task).toList()
}

class FleetColumn(
    val fleet: String,
    val profile: FleetProfile,
    /** Shots needed per game, by shooter; index = game. */
    val shots: Map<String, List<Int>>,
)

/** A sample mean with the half-width of its 95 % confidence interval: [mean] +/- [margin]. */
data class Estimate(val mean: Double, val margin: Double)

class BenchmarkReport(
    val games: Int,
    val seed: Long,
    val shooters: List<String>,
    val columns: List<FleetColumn>,
) {
    /** Mean shots and 95 % confidence half-width. */
    fun mean(shooter: String, fleet: String): Estimate = estimate(column(fleet).shots.getValue(shooter))

    /** Mean of per-game differences `shooter - baseline` on identical fleets, with 95 % margin. */
    fun pairedDifference(shooter: String, baseline: String, fleet: String): Estimate {
        val shots = column(fleet).shots
        val a = shots.getValue(shooter)
        val b = shots.getValue(baseline)
        return estimate(a.indices.map { a[it] - b[it] })
    }

    private fun column(fleet: String) = columns.first { it.fleet == fleet }

    fun format(): String = buildString {
        val width = 18
        fun row(label: String, cells: List<String>) =
            appendLine("${label.padEnd(26)}${cells.joinToString("") { it.padEnd(width) }}")
        fun pct(value: Double) = String.format(Locale.ROOT, "%.1f%%", 100 * value)
        fun plusMinus(value: Estimate, signed: Boolean = false) =
            String.format(Locale.ROOT, if (signed) "%+.2f +/- %.2f" else "%.2f +/- %.2f", value.mean, value.margin)

        appendLine("Benchmark: $games fleets per layout, seed $seed (repeat with --seed $seed)")
        appendLine("Shots needed to sink the whole fleet, mean +/- 95% CI; lower is better.")
        appendLine()
        row("fleet layout", columns.map { it.fleet })
        row("  occupied: edge", columns.map { pct(it.profile.edge) })
        row("  occupied: 2nd ring", columns.map { pct(it.profile.secondRing) })
        row("  occupied: inner", columns.map { pct(it.profile.inner) })
        appendLine()
        for (shooter in shooters) row(shooter, columns.map { plusMinus(mean(shooter, it.fleet)) })
        if (shooters.size > 1) {
            val baseline = shooters.first()
            appendLine()
            appendLine("Paired difference vs $baseline (same fleets; negative = fewer shots than $baseline):")
            shooters.drop(1).forEach { shooter ->
                row(shooter, columns.map { plusMinus(pairedDifference(shooter, baseline, it.fleet), signed = true) })
            }
        }
    }.trimEnd()

    private fun estimate(values: List<Int>): Estimate {
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / (values.size - 1)
        return Estimate(mean = mean, margin = 1.96 * sqrt(variance / values.size))
    }
}
