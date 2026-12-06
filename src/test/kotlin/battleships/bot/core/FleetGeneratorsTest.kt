package battleships.bot.core

import battleships.bot.assertLegalFleet
import battleships.cli.FleetProfile
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FleetGeneratorsTest {
    private val generators = mapOf(
        "uniform" to UniformFleetGenerator(),
        "sequential" to SequentialFleetGenerator,
    )

    @Test
    fun `every generator produces complete legal fleets in fleet order`() {
        for (generator in generators.values) {
            repeat(200) { seed -> assertLegalFleet(generator.generate(Random(seed)), inFleetOrder = true) }
        }
    }

    @Test
    fun `generators are reproducible for a given seed`() {
        for (generator in generators.values) {
            assertEquals(generator.generate(Random(42)), generator.generate(Random(42)))
        }
    }

    @Test
    fun `uniform layouts hug the edge, sequential ones do not`() {
        val uniform = FleetProfile.of((0..<1500).map { UniformFleetGenerator().generate(Random(it)) })
        val sequential = FleetProfile.of((0..<1500).map { SequentialFleetGenerator.generate(Random(it)) })

        assertTrue(uniform.edge in 0.36..0.395, "uniform edge ${uniform.edge}")
        assertTrue(uniform.secondRing in 0.20..0.24, "uniform 2nd ring ${uniform.secondRing}")
        assertTrue(sequential.edge in 0.30..0.335, "sequential edge ${sequential.edge}")
        assertTrue(sequential.secondRing in 0.27..0.30, "sequential 2nd ring ${sequential.secondRing}")
    }
}
