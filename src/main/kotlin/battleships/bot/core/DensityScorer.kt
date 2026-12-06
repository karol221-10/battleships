package battleships.bot.core

internal object DensityScorer {
    private const val EXACT_ESTIMATE_LIMIT = 1e9
    private const val EXACT_NODE_BUDGET = 2_000_000L
    private const val EXACT_TIME_BUDGET_NANOS = 150_000_000L

    fun scores(knowledge: BoardKnowledge): DoubleArray {
        val shipSizes = knowledge.remainingSizes
        val candidates = shipSizes.distinct().associateWith(knowledge::consistentPlacements)
        return exactScores(knowledge, shipSizes, candidates) ?: densityScores(knowledge, shipSizes, candidates)
    }

    private fun exactScores(knowledge: BoardKnowledge, shipSizes: List<Int>, candidates: Map<Int, IntArray>): DoubleArray? {
        if (shipSizes.isEmpty()) return null
        val perShip = shipSizes.map { candidates.getValue(it) }
        val estimate = perShip.fold(1.0) { acc, list -> acc * list.size }
        if (estimate > EXACT_ESTIMATE_LIMIT) return null

        val enumeration = LayoutEnumeration(shipSizes.toIntArray(), perShip.toTypedArray(), knowledge.hitsLo, knowledge.hitsHi)
        if (!enumeration.run() || enumeration.layouts == 0L) return null
        val scores = DoubleArray(CELL_COUNT)
        enumeration.weights.forEachIndexed { id, weight ->
            if (weight > 0) {
                for (cell in PlacementTable.cells[id]) scores[cell] += weight.toDouble()
            }
        }
        return scores
    }

    private fun densityScores(knowledge: BoardKnowledge, shipSizes: List<Int>, candidates: Map<Int, IntArray>): DoubleArray {
        if (knowledge.hasOpenHits) {
            val scores = placementDensity(knowledge, shipSizes, candidates, onlyCoveringHits = true)
            if (scores.any { it > 0.0 }) return scores
        }
        return placementDensity(knowledge, shipSizes, candidates, onlyCoveringHits = false)
    }

    /** Adds every candidate placement, weighted by how many ships of its size remain; optionally only those covering a hit. */
    private fun placementDensity(
        knowledge: BoardKnowledge,
        shipSizes: List<Int>,
        candidates: Map<Int, IntArray>,
        onlyCoveringHits: Boolean,
    ): DoubleArray {
        val scores = DoubleArray(CELL_COUNT)
        for ((size, ids) in candidates) {
            val ships = shipSizes.count { it == size }
            for (id in ids) {
                if (onlyCoveringHits && !PlacementTable.overlapsCells(id, knowledge.hitsLo, knowledge.hitsHi)) continue
                for (cell in PlacementTable.cells[id]) scores[cell] += ships.toDouble()
            }
        }
        return scores
    }

    private class LayoutEnumeration(
        private val sizes: IntArray,
        private val candidates: Array<IntArray>,
        private val hitsLo: Long,
        private val hitsHi: Long,
    ) {
        val weights = LongArray(PlacementTable.PLACEMENT_COUNT)
        var layouts = 0L
            private set
        private val path = IntArray(sizes.size)
        private var nodes = 0L
        private val deadline = System.nanoTime() + EXACT_TIME_BUDGET_NANOS
        private var aborted = false

        fun run(): Boolean {
            visit(ship = 0, blockedLo = 0L, blockedHi = 0L, coveredLo = 0L, coveredHi = 0L, firstCandidate = 0)
            return !aborted
        }

        private fun visit(ship: Int, blockedLo: Long, blockedHi: Long, coveredLo: Long, coveredHi: Long, firstCandidate: Int) {
            if (ship == sizes.size) {
                if (hitsLo and coveredLo.inv() == 0L && hitsHi and coveredHi.inv() == 0L) {
                    layouts++
                    for (id in path) weights[id]++
                }
                return
            }
            val options = candidates[ship]
            val start = if (ship > 0 && sizes[ship] == sizes[ship - 1]) firstCandidate else 0
            for (index in start..<options.size) {
                if (++nodes > EXACT_NODE_BUDGET || (nodes and 0xFFF == 0L && System.nanoTime() > deadline)) {
                    aborted = true
                }
                if (aborted) return
                val id = options[index]
                if (!PlacementTable.isFree(id, blockedLo, blockedHi)) continue
                path[ship] = id
                visit(
                    ship + 1,
                    blockedLo or PlacementTable.zoneLo[id],
                    blockedHi or PlacementTable.zoneHi[id],
                    coveredLo or PlacementTable.cellsLo[id],
                    coveredHi or PlacementTable.cellsHi[id],
                    index + 1,
                )
            }
        }
    }
}
