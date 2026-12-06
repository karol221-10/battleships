package battleships.cli

import battleships.bot.core.BotErrorListener
import battleships.bot.posterior.LayoutPrior
import battleships.bot.posterior.PosteriorBot
import battleships.bot.probability.ProbabilityBot
import jd.mg.ships.tournament.api.Bot
import kotlin.random.Random

/**
 * Bots selectable from the command line. Each one gets its own seeded [Random] for reproducible runs,
 * and a [LoggingBotErrorListener], so errors the bot recovers from on its own still reach the log.
 */
object BotRegistry {
    private val factories: Map<String, (Random, BotErrorListener) -> Bot> = linkedMapOf(
        "probability" to ::ProbabilityBot,
        "posterior-mix" to { random, errors -> PosteriorBot(random, LayoutPrior.MIXTURE, errorListener = errors) },
        "posterior-mix-focus" to { random, errors ->
            PosteriorBot(random, LayoutPrior.MIXTURE, focusOnHits = true, errorListener = errors)
        },
        "posterior-a" to { random, errors -> PosteriorBot(random, LayoutPrior.UNIFORM, errorListener = errors) },
        "posterior-b" to { random, errors -> PosteriorBot(random, LayoutPrior.SEQUENTIAL, errorListener = errors) },
    )

    val names: Set<String> get() = factories.keys

    fun create(name: String, random: Random): Bot = factoryFor(name)(random, LoggingBotErrorListener(name))

    fun requireKnown(name: String): String = name.also(::factoryFor)

    private fun factoryFor(name: String): (Random, BotErrorListener) -> Bot =
        factories[name] ?: throw UsageException("Unknown bot '$name'. Available bots: ${names.joinToString()}")
}
