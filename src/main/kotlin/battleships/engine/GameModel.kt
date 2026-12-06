package battleships.engine

import jd.mg.ships.tournament.api.ShipPlacement
import jd.mg.ships.tournament.api.Shot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

enum class PlayerId(val label: String) {
    PLAYER_1("player 1"),
    PLAYER_2("player 2"),
    ;

    val opponent: PlayerId get() = if (this == PLAYER_1) PLAYER_2 else PLAYER_1
}

data class GameConfig(
    val moveTimeout: Duration = 500.milliseconds,
    val maxConsecutiveInvalidMoves: Int = 3,
) {
    init {
        require(moveTimeout.isPositive()) { "moveTimeout must be positive" }
        require(maxConsecutiveInvalidMoves >= 1) { "maxConsecutiveInvalidMoves must be at least 1" }
    }
}

enum class EndReason {
    /** The winner sank the whole enemy fleet. */
    FLEET_SUNK,

    /** The loser made too many invalid moves in a row. */
    INVALID_MOVES,

    /** The loser exceeded the time limit for a single move. */
    TIMEOUT,
}

data class PlayerSummary(
    /** Ships in the order they were accepted; incomplete if the game ended during placement. */
    val fleet: List<ShipPlacement>,
    /** Valid shots fired by this player. */
    val shots: Int,
    val invalidMoves: Int,
    /** Longest time the bot spent in a single call. */
    val longestMove: Duration,
)

data class GameResult(
    val winner: PlayerId,
    val reason: EndReason,
    /** `null` if the game ended before shooting started. */
    val firstShooter: PlayerId?,
    val players: Map<PlayerId, PlayerSummary>,
) {
    fun summary(player: PlayerId): PlayerSummary = players.getValue(player)
}

/** Everything observable that happens during a game, in order. */
sealed interface GameEvent {
    data class ShipPlaced(val player: PlayerId, val ship: ShipPlacement) : GameEvent
    data class FirstShooterDrawn(val player: PlayerId) : GameEvent
    data class ShotResolved(val shooter: PlayerId, val shot: Shot) : GameEvent

    /** [cause] is what the bot threw, if the move was invalid because it threw. */
    data class InvalidMove(val player: PlayerId, val reason: String, val cause: Throwable? = null) : GameEvent
    data class GameFinished(val result: GameResult) : GameEvent
}

fun interface GameListener {
    fun onEvent(event: GameEvent)

    companion object {
        val None = GameListener {}
    }
}
