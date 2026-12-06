package battleships.bot.posterior
import battleships.bot.core.BoardKnowledge
import battleships.bot.core.DensityScorer
import battleships.bot.core.RandomFleetPlanner
import battleships.bot.core.SequentialFleetGenerator
import battleships.bot.core.pickHighestScore
import battleships.bot.probability.ProbabilityBot
import battleships.engine.EndReason
import battleships.engine.GameEngine
import battleships.engine.PlayerId
import battleships.engine.Rules
import battleships.engine.TargetBoard
import battleships.engine.occupiedCells
import jd.mg.ships.tournament.api.Direction.HORIZONTAL
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
import jd.mg.ships.tournament.api.ShotResult
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class PosteriorBotTest {

    private fun occupancy(knowledge: BoardKnowledge, model: LayoutSampler.Model, samples: Int = 20_000): DoubleArray =
        LayoutSampler(knowledge, Random(1)).run(samples, Long.MAX_VALUE).occupancy(model)

    private fun cellOf(position: Position) = position.y * Rules.BOARD_SIZE + position.x

    private fun assertClose(expected: DoubleArray, actual: DoubleArray, tolerance: Double) {
        val worst = expected.indices.maxBy { abs(expected[it] - actual[it]) }
        assertTrue(
            abs(expected[worst] - actual[worst]) <= tolerance,
            "cell $worst: expected ${expected[worst]}, sampled ${actual[worst]}",
        )
    }

    private fun rejectionOccupancy(
        draws: Int,
        misses: Set<Position>,
        hits: Set<Position>,
        sunk: ShipPlacement? = null,
    ): DoubleArray {
        val occupancy = DoubleArray(Rules.BOARD_SIZE * Rules.BOARD_SIZE)
        var accepted = 0
        val random = Random(99)
        repeat(draws) {
            val fleet = SequentialFleetGenerator.generate(random)
            val occupied = fleet.flatMapTo(HashSet()) { it.occupiedCells() }
            val consistent = occupied.none { it in misses } && occupied.containsAll(hits) && (sunk == null || sunk in fleet)
            if (consistent) {
                accepted++
                fleet.filter { it != sunk }.flatMap { it.occupiedCells() }.forEach { occupancy[cellOf(it)]++ }
            }
        }
        check(accepted > 2_000) { "too few accepted layouts: $accepted" }
        return DoubleArray(occupancy.size) { occupancy[it] / accepted }
    }

    @Test
    fun `uniform posterior matches exact enumeration in the endgame`() {
        val fleet = SequentialFleetGenerator.generate(Random(5))
        val board = TargetBoard(fleet)
        val knowledge = BoardKnowledge()
        val fired = HashSet<Position>()
        val random = Random(2)
        while (knowledge.remainingSizes.size > 3 || knowledge.hasOpenHits) {
            val available = Rules.ALL_POSITIONS.filter { it !in fired }
            val position = pickHighestScore(DensityScorer.scores(knowledge), available, random)
            fired += position
            knowledge.record(board.receiveShot(position))
        }

        val counts = DensityScorer.scores(knowledge)
        val layouts = counts.sum() / knowledge.remainingSizes.sum()
        val exact = DoubleArray(counts.size) { counts[it] / layouts }

        assertClose(exact, occupancy(knowledge, LayoutSampler.Model.UNIFORM), tolerance = 0.03)
    }

    @Test
    fun `sequential posterior matches the sequential generator conditioned on misses and a hit`() {
        val misses = setOf(
            Position(0, 0),
            Position(2, 2),
            Position(4, 4),
            Position(6, 6),
            Position(8, 8),
            Position(1, 7),
            Position(7, 1),
            Position(3, 5),
        )
        val hit = Position(5, 5)
        val knowledge = BoardKnowledge()
        for (miss in misses) knowledge.record(Shot(miss, ShotResult.MISS))
        knowledge.record(Shot(hit, ShotResult.HIT))

        val expected = rejectionOccupancy(300_000, misses, setOf(hit))
        assertClose(expected, occupancy(knowledge, LayoutSampler.Model.SEQUENTIAL, samples = 100_000), tolerance = 0.03)
    }

    @Test
    fun `sequential posterior accounts for the slot of a sunk ship`() {
        val sunk = ShipPlacement(5, Position(0, 0), HORIZONTAL)
        val knowledge = BoardKnowledge()
        sunk.occupiedCells().dropLast(1).forEach { knowledge.record(Shot(it, ShotResult.HIT)) }
        knowledge.record(Shot(sunk.occupiedCells().last(), ShotResult.SUNK, sunk))

        val expected = rejectionOccupancy(600_000, emptySet(), emptySet(), sunk)
        assertClose(expected, occupancy(knowledge, LayoutSampler.Model.SEQUENTIAL), tolerance = 0.03)
    }

    @Test
    fun `models disagree where the generators do`() {
        val empty = BoardKnowledge()
        val uniform = occupancy(empty, LayoutSampler.Model.UNIFORM)
        val sequential = occupancy(empty, LayoutSampler.Model.SEQUENTIAL)
        val cell = cellOf(Position(4, 1))
        assertTrue(sequential[cell] - uniform[cell] > 0.04, "uniform ${uniform[cell]}, sequential ${sequential[cell]}")
    }

    @Test
    fun `after a single hit cells two away are likelier than neighbours`() {
        val knowledge = BoardKnowledge().apply { record(Shot(Position(5, 5), ShotResult.HIT)) }
        for (model in LayoutSampler.Model.entries) {
            val occupancy = occupancy(knowledge, model, samples = 100_000)
            val neighbour = listOf(Position(4, 5), Position(6, 5), Position(5, 4), Position(5, 6)).maxOf { occupancy[cellOf(it)] }
            val twoAway = listOf(Position(3, 5), Position(7, 5), Position(5, 3), Position(5, 7)).maxOf { occupancy[cellOf(it)] }
            assertTrue(twoAway > neighbour, "$model: two away $twoAway, neighbour $neighbour")
        }
    }

    @Test
    fun `with focus on hits shoots an edge neighbour after a single hit`() {
        val neighbours = setOf(Position(4, 5), Position(6, 5), Position(5, 4), Position(5, 6))
        repeat(5) { seed ->
            val bot = PosteriorBot(Random(seed), focusOnHits = true)
            bot.onShotResult(Shot(Position(5, 5), ShotResult.HIT))
            val shot = bot.chooseShot(Rules.ALL_POSITIONS.filter { it != Position(5, 5) })
            assertTrue(shot in neighbours, "got $shot")
        }
    }

    @Test
    fun `plays complete games within the time limit and without invalid moves`() {
        for (prior in LayoutPrior.entries) {
            repeat(4) { seed ->
                val result = GameEngine(random = Random(seed)).play(PosteriorBot(Random(seed), prior), ProbabilityBot(Random(-seed)))
                val summary = result.summary(PlayerId.PLAYER_1)
                assertTrue(result.reason == EndReason.FLEET_SUNK)
                assertEquals(0, summary.invalidMoves)
                assertTrue(summary.longestMove < 400.milliseconds, "slow move: ${summary.longestMove}")
            }
        }
    }

    @Test
    fun `planner with a layout generator places exactly the generated fleet`() {
        val planner = RandomFleetPlanner(Random(3), SequentialFleetGenerator)
        val fleet = mutableListOf<ShipPlacement>()
        val remaining = Rules.FLEET_SIZES.toMutableList()
        while (remaining.isNotEmpty()) {
            val ship = planner.nextShip(fleet.toList(), remaining.toList())
            fleet += ship
            remaining.remove(ship.size)
        }
        assertEquals(SequentialFleetGenerator.generate(Random(3)), fleet)
    }
}
