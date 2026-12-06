package battleships.cli

import battleships.bot.assertLegalFleet
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class PlannerFleetGeneratorTest {

    @Test
    fun `produces complete legal fleets in fleet order`() {
        repeat(200) { seed -> assertLegalFleet(PlannerFleetGenerator.generate(Random(seed)), inFleetOrder = true) }
    }

    @Test
    fun `is reproducible for a given seed`() {
        assertEquals(PlannerFleetGenerator.generate(Random(42)), PlannerFleetGenerator.generate(Random(42)))
    }
}
