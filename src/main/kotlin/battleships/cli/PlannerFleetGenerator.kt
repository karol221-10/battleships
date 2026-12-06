package battleships.cli

import battleships.bot.core.FleetGenerator
import battleships.bot.core.RandomFleetPlanner
import battleships.engine.Rules
import jd.mg.ships.tournament.api.ShipPlacement
import kotlin.random.Random

/**
 * The layouts [RandomFleetPlanner] produces on an empty board: randomised depth-first search.
 * A benchmark fleet only: no bot places its fleet this way.
 */
object PlannerFleetGenerator : FleetGenerator {
    override fun generate(random: Random): List<ShipPlacement> {
        val planner = RandomFleetPlanner(random)
        val fleet = mutableListOf<ShipPlacement>()
        val remaining = Rules.FLEET_SIZES.toMutableList()
        while (remaining.isNotEmpty()) {
            val ship = planner.nextShip(fleet.toList(), remaining.toList())
            fleet += ship
            remaining.remove(ship.size)
        }
        return fleet
    }
}
