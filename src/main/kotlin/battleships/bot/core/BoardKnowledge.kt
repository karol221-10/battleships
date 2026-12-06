package battleships.bot.core

import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.Shot
import jd.mg.ships.tournament.api.ShotResult
import kotlin.random.Random

internal class BoardKnowledge {
    var forbiddenLo = 0L
        private set
    var forbiddenHi = 0L
        private set

    var hitsLo = 0L
        private set
    var hitsHi = 0L
        private set

    private val _remainingSizes = FLEET_SIZES.sortedDescending().toMutableList()
    private val _sunkShipIds = mutableListOf<Int>()

    val remainingSizes: List<Int> get() = _remainingSizes

    val sunkShipIds: List<Int> get() = _sunkShipIds

    val hasOpenHits: Boolean get() = hitsLo != 0L || hitsHi != 0L

    fun record(shot: Shot) {
        val cell = cellIndex(shot.position) ?: return
        when (shot.result) {
            ShotResult.MISS -> {
                forbiddenLo = forbiddenLo or lowBit(cell)
                forbiddenHi = forbiddenHi or highBit(cell)
            }

            ShotResult.HIT -> addHit(cell)

            ShotResult.SUNK -> {
                val ship = shot.sunkShip
                val id = ship?.let(PlacementTable::idOf)
                if (id == null) {
                    addHit(cell)
                    return
                }
                hitsLo = hitsLo and PlacementTable.cellsLo[id].inv()
                hitsHi = hitsHi and PlacementTable.cellsHi[id].inv()
                forbiddenLo = forbiddenLo or PlacementTable.zoneLo[id]
                forbiddenHi = forbiddenHi or PlacementTable.zoneHi[id]
                _remainingSizes.remove(ship.size)
                _sunkShipIds += id
            }
        }
    }

    fun consistentPlacements(size: Int): IntArray = PlacementTable.idsOfSize(size).filter { id ->
        PlacementTable.cellsLo[id] and forbiddenLo == 0L &&
            PlacementTable.cellsHi[id] and forbiddenHi == 0L &&
            PlacementTable.ringLo[id] and hitsLo == 0L &&
            PlacementTable.ringHi[id] and hitsHi == 0L
    }.toIntArray()

    private fun addHit(cell: Int) {
        hitsLo = hitsLo or lowBit(cell)
        hitsHi = hitsHi or highBit(cell)
    }
}

internal const val CELL_COUNT = BOARD_SIZE * BOARD_SIZE

internal fun cellIndex(position: Position): Int? =
    if (position.x in 0..<BOARD_SIZE && position.y in 0..<BOARD_SIZE) position.y * BOARD_SIZE + position.x else null

internal fun pickHighestScore(scores: DoubleArray?, availablePositions: List<Position>, random: Random): Position {
    if (scores == null) return availablePositions.random(random)
    var best = Double.NEGATIVE_INFINITY
    val ties = ArrayList<Position>()
    for (position in availablePositions) {
        val score = cellIndex(position)?.let { scores[it] } ?: continue
        when {
            score > best -> {
                best = score
                ties.clear()
                ties += position
            }

            score == best -> ties += position
        }
    }
    return if (ties.isEmpty()) availablePositions.random(random) else ties.random(random)
}
