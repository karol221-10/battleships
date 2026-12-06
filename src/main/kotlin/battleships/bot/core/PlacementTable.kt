package battleships.bot.core

import jd.mg.ships.tournament.api.ShipPlacement

internal object PlacementTable {
    private val placements: List<ShipPlacement> = FLEET_SIZES.distinct().sorted().flatMap(::allPlacements)
    private val idByPlacement: Map<ShipPlacement, Int> = placements.withIndex().associate { (id, p) -> p to id }
    private val idsBySize: Map<Int, IntArray> =
        placements.indices.groupBy { placements[it].size }.mapValues { it.value.toIntArray() }

    val PLACEMENT_COUNT = placements.size

    val cells: Array<IntArray> = Array(PLACEMENT_COUNT) { id ->
        placements[id].occupiedCells().map { it.y * BOARD_SIZE + it.x }.toIntArray()
    }

    private val zones: Array<IntArray> = Array(PLACEMENT_COUNT) { id ->
        val occupied = placements[id].occupiedCells()
        (occupied + occupied.flatMap { it.orthogonalNeighbours() })
            .distinct().map { it.y * BOARD_SIZE + it.x }.toIntArray()
    }

    val cellsLo = LongArray(PLACEMENT_COUNT) { maskLo(cells[it]) }
    val cellsHi = LongArray(PLACEMENT_COUNT) { maskHi(cells[it]) }
    val zoneLo = LongArray(PLACEMENT_COUNT) { maskLo(zones[it]) }
    val zoneHi = LongArray(PLACEMENT_COUNT) { maskHi(zones[it]) }

    val ringLo = LongArray(PLACEMENT_COUNT) { zoneLo[it] and cellsLo[it].inv() }
    val ringHi = LongArray(PLACEMENT_COUNT) { zoneHi[it] and cellsHi[it].inv() }

    fun idsOfSize(size: Int): IntArray = idsBySize[size] ?: IntArray(0)
    fun idOf(ship: ShipPlacement): Int? = idByPlacement[ship]
    fun placement(id: Int): ShipPlacement = placements[id]

    // Mask tests used in the samplers' hot loops: plain calls on primitives, which the JIT inlines.

    /** Whether placement [id] occupies any cell of the mask ([lo], [hi]). */
    fun overlapsCells(id: Int, lo: Long, hi: Long): Boolean = cellsLo[id] and lo != 0L || cellsHi[id] and hi != 0L

    /** Whether placement [id] occupies no cell of the blocked mask. */
    fun isFree(id: Int, blockedLo: Long, blockedHi: Long): Boolean = cellsLo[id] and blockedLo == 0L && cellsHi[id] and blockedHi == 0L

    /** Whether the ring of cells around placement [id] (its zone minus its cells) touches the mask ([lo], [hi]). */
    fun ringOverlaps(id: Int, lo: Long, hi: Long): Boolean = ringLo[id] and lo != 0L || ringHi[id] and hi != 0L

    /** How many of [ids] are free of the blocked mask. */
    fun countFree(ids: IntArray, blockedLo: Long, blockedHi: Long): Int {
        var count = 0
        for (id in ids) {
            if (isFree(id, blockedLo, blockedHi)) count++
        }
        return count
    }

    private fun maskLo(cells: IntArray) = cells.fold(0L) { mask, cell -> mask or lowBit(cell) }
    private fun maskHi(cells: IntArray) = cells.fold(0L) { mask, cell -> mask or highBit(cell) }
}

internal fun lowBit(cell: Int): Long = if (cell < 64) 1L shl cell else 0L
internal fun highBit(cell: Int): Long = if (cell >= 64) 1L shl (cell - 64) else 0L
