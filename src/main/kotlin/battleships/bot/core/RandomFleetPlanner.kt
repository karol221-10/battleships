package battleships.bot.core
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import kotlin.random.Random

/**
 * Answers `placeShip` calls one ship at a time from a random, complete and legal fleet layout.
 *
 * Planning the whole fleet up front avoids painting itself into a corner with the last ships.
 * On an empty board the plan comes from [generator] if given, otherwise from a randomised depth-first
 * search. If the accepted fleet ever diverges from the plan, the rest of the fleet is planned again
 * around the ships that were actually accepted.
 */
class RandomFleetPlanner(
    private val random: Random,
    private val generator: FleetGenerator? = null,
) {
    private var plan: List<ShipPlacement> = emptyList()

    fun nextShip(ownFleet: List<ShipPlacement>, remainingSizes: List<Int>): ShipPlacement {
        if (!planMatches(ownFleet, remainingSizes)) {
            val freshFleet = ownFleet.isEmpty() && remainingSizes.sorted() == FLEET_SIZES.sorted()
            val rest = if (freshFleet && generator != null) {
                generator.generate(random)
            } else {
                completeFleet(ownFleet, remainingSizes) ?: return fallback(ownFleet, remainingSizes)
            }
            plan = ownFleet + rest
        }
        return plan.first { it !in ownFleet }
    }

    private fun planMatches(ownFleet: List<ShipPlacement>, remainingSizes: List<Int>): Boolean {
        if (!plan.containsAll(ownFleet)) return false
        val pending = plan.filter { it !in ownFleet }
        return pending.map { it.size }.sorted() == remainingSizes.sorted()
    }

    private fun completeFleet(ownFleet: List<ShipPlacement>, sizes: List<Int>): List<ShipPlacement>? {
        var budget = SEARCH_BUDGET

        fun search(blocked: Set<Position>, rest: List<Int>): List<ShipPlacement>? {
            if (rest.isEmpty()) return emptyList()
            for (candidate in allPlacements(rest.first()).shuffled(random)) {
                if (--budget < 0) return null
                val cells = candidate.occupiedCells()
                if (cells.any { it in blocked }) continue
                val tail = search(blocked + blockedBy(cells), rest.drop(1)) ?: continue
                return listOf(candidate) + tail
            }
            return null
        }

        return search(ownFleet.flatMapTo(HashSet()) { blockedBy(it.occupiedCells()) }, sizes.sortedDescending())
    }

    private fun fallback(ownFleet: List<ShipPlacement>, remainingSizes: List<Int>): ShipPlacement {
        val blocked = ownFleet.flatMapTo(HashSet()) { blockedBy(it.occupiedCells()) }
        return remainingSizes.sortedDescending().asSequence()
            .flatMap { allPlacements(it).asSequence() }
            .firstOrNull { ship -> ship.occupiedCells().none { it in blocked } }
            ?: allPlacements(remainingSizes.first()).first()
    }

    private fun blockedBy(cells: List<Position>): Set<Position> =
        cells.flatMapTo(HashSet(cells)) { it.orthogonalNeighbours() }

    private companion object {
        const val SEARCH_BUDGET = 20_000
    }
}
