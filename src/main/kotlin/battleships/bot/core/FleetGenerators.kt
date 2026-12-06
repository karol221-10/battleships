package battleships.bot.core
import jd.mg.ships.tournament.api.ShipPlacement
import kotlin.random.Random

/** Produces a complete legal fleet, in the order 5, 4, 4, 3, 3, 3, 2, 2, 2, 2. */
fun interface FleetGenerator {
    fun generate(random: Random): List<ShipPlacement>
}

/**
 * Model "B": ships placed one by one, largest first, each uniformly among the placements still
 * legal next to the ships already placed; starts over on a dead end. This is how a straightforward
 * `placeShip` implementation behaves. It does **not** make all layouts equally likely.
 */
object SequentialFleetGenerator : FleetGenerator {
    override fun generate(random: Random): List<ShipPlacement> = generateIds(random).map(PlacementTable::placement)

    internal fun generateIds(random: Random): IntArray {
        while (true) {
            val ids = IntArray(FLEET_SIZES.size)
            var blockedLo = 0L
            var blockedHi = 0L
            var complete = true
            for ((index, size) in FLEET_SIZES.withIndex()) {
                val id = pickLegal(PlacementTable.idsOfSize(size), blockedLo, blockedHi, random)
                if (id < 0) {
                    complete = false
                    break
                }
                ids[index] = id
                blockedLo = blockedLo or PlacementTable.zoneLo[id]
                blockedHi = blockedHi or PlacementTable.zoneHi[id]
            }
            if (complete) return ids
        }
    }
}

/**
 * Model "A": every legal layout equally likely. Sampled with a Gibbs chain over ships: starting from
 * a sequential layout, each step re-draws one ship uniformly among the placements legal next to all
 * the others. That step leaves the uniform distribution over layouts unchanged, so after enough
 * sweeps the layout is (approximately) a uniform draw.
 */
class UniformFleetGenerator(private val sweeps: Int = DEFAULT_SWEEPS) : FleetGenerator {
    init {
        require(sweeps >= 0) { "sweeps must not be negative" }
    }

    override fun generate(random: Random): List<ShipPlacement> {
        val ids = SequentialFleetGenerator.generateIds(random)
        repeat(sweeps) {
            for (ship in ids.indices) {
                var blockedLo = 0L
                var blockedHi = 0L
                for (other in ids.indices) {
                    if (other == ship) continue
                    blockedLo = blockedLo or PlacementTable.zoneLo[ids[other]]
                    blockedHi = blockedHi or PlacementTable.zoneHi[ids[other]]
                }
                ids[ship] = pickLegal(PlacementTable.idsOfSize(FLEET_SIZES[ship]), blockedLo, blockedHi, random)
            }
        }
        return ids.map(PlacementTable::placement)
    }

    companion object {
        const val DEFAULT_SWEEPS = 200
    }
}

private fun pickLegal(options: IntArray, blockedLo: Long, blockedHi: Long, random: Random): Int {
    var legal = 0
    for (id in options) if (isFree(id, blockedLo, blockedHi)) legal++
    if (legal == 0) return -1
    var skip = random.nextInt(legal)
    for (id in options) {
        if (!isFree(id, blockedLo, blockedHi)) continue
        if (skip-- == 0) return id
    }
    error("unreachable")
}

private fun isFree(id: Int, blockedLo: Long, blockedHi: Long): Boolean =
    PlacementTable.cellsLo[id] and blockedLo == 0L && PlacementTable.cellsHi[id] and blockedHi == 0L
