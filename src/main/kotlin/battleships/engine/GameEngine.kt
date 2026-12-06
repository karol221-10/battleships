package battleships.engine

import battleships.engine.BotCall.Completed
import battleships.engine.BotCall.Failed
import battleships.engine.BotCall.TimedOut
import jd.mg.ships.tournament.api.Bot
import jd.mg.ships.tournament.api.Position
import jd.mg.ships.tournament.api.ShipPlacement
import kotlin.random.Random

/**
 * Plays one game between two bots and reports every step to [listener].
 *
 * Rules enforced here, never trusted to the bots:
 * - each ship placement is validated; an invalid one is retried by the same bot,
 * - only positions not shot before are accepted,
 * - [GameConfig.maxConsecutiveInvalidMoves] invalid moves in a row lose the game,
 *   and so does a single call exceeding [GameConfig.moveTimeout],
 * - the first shooter is drawn at random and the turn passes after every valid shot.
 *
 * A bot that throws counts as making an invalid move. That includes `onShotResult`,
 * although the shot itself still stands.
 */
class GameEngine(
    private val config: GameConfig = GameConfig(),
    private val random: Random = Random.Default,
    private val listener: GameListener = GameListener.None,
) {
    fun play(player1: Bot, player2: Bot): GameResult =
        GuardedBot(player1, config.moveTimeout, "bot-player-1").use { guarded1 ->
            GuardedBot(player2, config.moveTimeout, "bot-player-2").use { guarded2 ->
                Match(mapOf(PlayerId.PLAYER_1 to PlayerState(guarded1), PlayerId.PLAYER_2 to PlayerState(guarded2)))
                    .play()
            }
        }

    private class PlayerState(val bot: GuardedBot) {
        val fleet = mutableListOf<ShipPlacement>()
        var board: TargetBoard? = null
        val firedAt = HashSet<Position>()
        var shots = 0
        var invalidMoves = 0
        var invalidStreak = 0
    }

    private class Forfeit(val loser: PlayerId, val reason: EndReason) :
        RuntimeException(null, null, false, false)

    private data class Outcome(val winner: PlayerId, val reason: EndReason)

    private inner class Match(private val players: Map<PlayerId, PlayerState>) {
        private var firstShooter: PlayerId? = null

        fun play(): GameResult {
            val (winner, reason) = try {
                for (id in PlayerId.entries) placeFleet(id)
                shootUntilFleetSunk()
            } catch (forfeit: Forfeit) {
                Outcome(winner = forfeit.loser.opponent, reason = forfeit.reason)
            }
            val result = GameResult(
                winner = winner,
                reason = reason,
                firstShooter = firstShooter,
                players = players.mapValues { (_, state) ->
                    PlayerSummary(state.fleet.toList(), state.shots, state.invalidMoves, state.bot.longestCall)
                },
            )
            listener.onEvent(GameEvent.GameFinished(result))
            return result
        }

        private fun placeFleet(id: PlayerId) {
            val player = players.getValue(id)
            val remaining = Rules.FLEET_SIZES.toMutableList()
            while (remaining.isNotEmpty()) {
                val ownFleet = player.fleet.toList()
                val sizes = remaining.toList()
                val ship = ask(id, "placeShip") { placeShip(ownFleet, sizes) } ?: continue
                val error = PlacementValidator.validate(ownFleet, sizes, ship)
                if (error != null) {
                    invalidMove(id, error)
                    continue
                }
                player.fleet += ship
                remaining.remove(ship.size)
                player.invalidStreak = 0
                listener.onEvent(GameEvent.ShipPlaced(id, ship))
            }
            player.board = TargetBoard(player.fleet)
        }

        private fun shootUntilFleetSunk(): Outcome {
            var shooterId = if (random.nextBoolean()) PlayerId.PLAYER_1 else PlayerId.PLAYER_2
            firstShooter = shooterId
            listener.onEvent(GameEvent.FirstShooterDrawn(shooterId))
            while (true) {
                val shooter = players.getValue(shooterId)
                val targetBoard = checkNotNull(players.getValue(shooterId.opponent).board)
                val position = requestValidShot(shooterId)

                val shot = targetBoard.receiveShot(position)
                shooter.firedAt += position
                shooter.shots++
                shooter.invalidStreak = 0
                listener.onEvent(GameEvent.ShotResolved(shooterId, shot))

                ask(shooterId, "onShotResult") { onShotResult(shot) }

                if (targetBoard.isFleetSunk) return Outcome(winner = shooterId, reason = EndReason.FLEET_SUNK)
                shooterId = shooterId.opponent
            }
        }

        private fun requestValidShot(id: PlayerId): Position {
            val player = players.getValue(id)
            while (true) {
                val available = Rules.ALL_POSITIONS.filter { it !in player.firedAt }
                val position = ask(id, "chooseShot") { chooseShot(available) } ?: continue
                when {
                    !Rules.isOnBoard(position) -> invalidMove(id, "shot ${position.describe()} is off the board")
                    position in player.firedAt -> invalidMove(id, "position ${position.describe()} was already shot")
                    else -> return position
                }
            }
        }

        /**
         * Calls the bot and returns its answer, or `null` once the call has been recorded as an invalid move
         * (it threw, or returned `null` despite the contract, which a bot compiled from Java can do).
         * A timeout forfeits the game.
         */
        private fun <T> ask(id: PlayerId, operation: String, action: Bot.() -> T): T? =
            when (val call = players.getValue(id).bot.call(action)) {
                is Completed -> call.value ?: null.also { invalidMove(id, "$operation returned null") }
                is Failed -> null.also { invalidMove(id, "$operation threw ${call.error}", call.error) }
                TimedOut -> throw Forfeit(id, EndReason.TIMEOUT)
            }

        private fun invalidMove(id: PlayerId, reason: String, cause: Throwable? = null) {
            val player = players.getValue(id)
            player.invalidMoves++
            player.invalidStreak++
            listener.onEvent(GameEvent.InvalidMove(id, reason, cause))
            if (player.invalidStreak >= config.maxConsecutiveInvalidMoves) {
                throw Forfeit(id, EndReason.INVALID_MOVES)
            }
        }
    }
}
