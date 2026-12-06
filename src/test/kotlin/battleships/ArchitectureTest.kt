package battleships

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.architecture.KoArchitectureCreator.assertArchitecture
import com.lemonappdev.konsist.api.architecture.Layer
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Keeps the package layering that a multi-module build would enforce:
 *
 *   api  <-  bot            (the bot must stay copyable with only the tournament API)
 *   api  <-  engine  <-  log
 *   cli  ->  everything     (composition root)
 *
 * Production sources only: tests may cross layers, e.g. bot tests use the engine as a referee.
 */
class ArchitectureTest {

    @Test
    fun `production packages depend only on the layers below them`() {
        Konsist.scopeFromProduction().assertArchitecture {
            val api = Layer("API", "jd.mg.ships.tournament.api..")
            val bot = Layer("Bot", "battleships.bot..")
            val engine = Layer("Engine", "battleships.engine..")
            val log = Layer("Log", "battleships.log..")
            val cli = Layer("CLI", "battleships.cli..")

            api.dependsOnNothing()
            bot.dependsOn(api)
            engine.dependsOn(api)
            log.dependsOn(api, engine)
            cli.dependsOn(api, bot, engine, log)
        }
    }

    /** The task requires the game logic and the bot to work without extra libraries: only `cli` may use one. */
    @Test
    fun `only cli uses third-party libraries`() {
        val offending = Konsist.scopeFromProduction().files
            .filterNot { it.packagee?.name.orEmpty().startsWith("battleships.cli") }
            .flatMap { file -> file.imports.map { "${file.name}: ${it.name}" } }
            .filter { it.substringAfter(": ").startsWith("org.") || it.substringAfter(": ").startsWith("com.") }
        assertEquals(emptyList(), offending)
    }

    /**
     * Inside the bot package each bot has its own package and shares only the building blocks in `core`:
     *
     *   core  <-  posterior, probability
     *
     * Bots never depend on one another, so the tournament bot can be copied without the others.
     * Every bot file must sit in one of these packages: a file directly in `battleships.bot` belongs to no layer and fails the test.
     */
    @Test
    fun `bot packages depend only on core, never on other bots`() {
        val checkedPackages = listOf("battleships.bot", "jd.mg.ships.tournament.api")
        Konsist.scopeFromProduction().files
            .filter { file ->
                val name = file.packagee?.name.orEmpty()
                checkedPackages.any { name == it || name.startsWith("$it.") }
            }
            .assertArchitecture {
                val api = Layer("API", "jd.mg.ships.tournament.api..")
                val core = Layer("Bot core", "battleships.bot.core..")
                val posterior = Layer("PosteriorBot", "battleships.bot.posterior..")
                val probability = Layer("ProbabilityBot", "battleships.bot.probability..")

                api.dependsOnNothing()
                core.dependsOn(api)
                posterior.dependsOn(api, core)
                probability.dependsOn(api, core)
            }
    }
}
