package battleships.cli

import battleships.engine.PlayerId
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readLines
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CliTest {
    private val buffer = ByteArrayOutputStream()
    private val cli = Cli(PrintStream(buffer, true, Charsets.UTF_8))
    private val output get() = buffer.toString(Charsets.UTF_8)

    private fun tempDir(): Path = Files.createTempDirectory("battleships-cli-test")

    @Test
    fun `run plays one game and writes one log`() {
        val dir = tempDir()
        assertEquals(0, cli.execute(arrayOf("run", "--seed", "7", "--out", dir.toString())))

        val logs = dir.listDirectoryEntries()
        assertEquals(1, logs.size)
        assertTrue(Regex("""ships-game-\d{8}-\d{6}\.log""").matches(logs.single().name))
        assertTrue(logs.single().readLines().any { it.contains(" game-over: ") })
        assertTrue(output.contains("Seed: 7"))
    }

    @Test
    fun `same seed gives the same game`() {
        fun gameLines(): List<String> {
            val dir = tempDir()
            cli.execute(arrayOf("--seed=99", "--out=$dir"))
            return dir.listDirectoryEntries().single().readLines().map { it.substringAfter(' ') }
        }
        assertEquals(gameLines(), gameLines())
    }

    @Test
    fun `simulate prints statistics and can keep every log`() {
        val dir = tempDir()
        assertEquals(
            0,
            cli.execute(arrayOf("simulate", "--games", "5", "--seed", "3", "--player1", "probability", "--log-dir", dir.toString())),
        )
        assertTrue(output.contains("Simulated 5 games, seed 3"))
        assertEquals(5, dir.listDirectoryEntries("ships-game-*.log").size)
    }

    @Test
    fun `parallel simulation gives the same results as sequential`() {
        val sequential = Simulation().run("probability", "probability", 12, seed = 5)
        val parallel = Simulation().run("probability", "probability", 12, seed = 5, parallelism = 4)
        for (id in PlayerId.entries) {
            assertEquals(sequential.players.getValue(id).wins, parallel.players.getValue(id).wins)
            assertEquals(sequential.players.getValue(id).shotsPerWin, parallel.players.getValue(id).shotsPerWin)
        }
    }

    @Test
    fun `benchmark compares shooters on every fleet layout`() {
        assertEquals(0, cli.execute(arrayOf("benchmark", "--games", "3", "--seed", "4", "--shooters", "probability,posterior-a")))
        assertTrue(output.contains("Benchmark: 3 fleets per layout, seed 4"))
        assertTrue(output.contains("uniform") && output.contains("sequential") && output.contains("planner"))
        assertTrue(output.contains("Paired difference vs probability"))
    }

    @Test
    fun `benchmark gives the same numbers for the same seed`() {
        val report = { Benchmark().run(listOf("probability"), listOf("sequential"), 30, 8).mean("probability", "sequential") }
        assertEquals(report(), report())
    }

    @Test
    fun `rejects unknown options and bots`() {
        assertFailsWith<UsageException> { cli.execute(arrayOf("benchmark", "--fleets", "square")) }
        assertFailsWith<UsageException> { cli.execute(arrayOf("benchmark", "--shooters", ",")) }
        assertFailsWith<UsageException> { cli.execute(arrayOf("run", "--colour", "red")) }
        assertFailsWith<UsageException> { cli.execute(arrayOf("run", "--player1", "nope")) }
        assertFailsWith<UsageException> { cli.execute(arrayOf("simulate", "--games", "many")) }
        assertFailsWith<UsageException> { cli.execute(arrayOf("fly")) }
    }
}
