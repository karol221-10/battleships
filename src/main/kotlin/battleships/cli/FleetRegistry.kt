package battleships.cli

import battleships.bot.core.FleetGenerator
import battleships.bot.core.SequentialFleetGenerator
import battleships.bot.core.UniformFleetGenerator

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
