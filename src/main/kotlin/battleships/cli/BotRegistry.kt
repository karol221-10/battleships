package battleships.cli

import battleships.bot.posterior.LayoutPrior
import battleships.bot.posterior.PosteriorBot
import battleships.bot.probability.ProbabilityBot
import jd.mg.ships.tournament.api.Bot
import kotlin.random.Random

/** Bots selectable from the command line. Each one gets its own seeded [Random] for reproducible runs. */
object BotRegistry {
    private val factories: Map<String, (Random) -> Bot> = linkedMapOf(
        "probability" to ::ProbabilityBot,
        "posterior-mix" to { random -> PosteriorBot(random, LayoutPrior.MIXTURE) },
        "posterior-mix-focus" to { random -> PosteriorBot(random, LayoutPrior.MIXTURE, focusOnHits = true) },
        "posterior-a" to { random -> PosteriorBot(random, LayoutPrior.UNIFORM) },
        "posterior-b" to { random -> PosteriorBot(random, LayoutPrior.SEQUENTIAL) },
    )

    val names: Set<String> get() = factories.keys

    fun create(name: String, random: Random): Bot {
        val factory = factories[name]
            ?: throw UsageException("Unknown bot '$name'. Available bots: ${names.joinToString()}")
        return factory(random)
    }

    fun requireKnown(name: String): String {
        if (name !in factories) throw UsageException("Unknown bot '$name'. Available bots: ${names.joinToString()}")
        return name
    }
}
