package battleships.log

import battleships.engine.GameEvent
import battleships.engine.GameListener
import battleships.engine.GameResult
import battleships.engine.PlayerId
import battleships.engine.describe
import battleships.engine.describeResult
import java.io.Writer
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Writes the game log from the point of view of [perspective] (player 1 by default):
 *
 * ```
 * 19:59:48.680 place-ship: size=5 pos=(9,3) dir=vertical
 * 19:59:48.690 shot: pos=(0,2) result=miss
 * 19:59:48.699 enemy-shot: pos=(7,5) result=sunk ship-size=4
 * 19:59:48.786 game-over: result=loss total-shots=48 enemy-total-shots=48
 * 19:59:48.787 enemy-ship: size=5 pos=(0,5) dir=horizontal
 * ```
 *
 * Invalid moves are not part of the format and are not written.
 */
class GameLogWriter(
    private val out: Writer,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val perspective: PlayerId = PlayerId.PLAYER_1,
) : GameListener {

    override fun onEvent(event: GameEvent) {
        when (event) {
            is GameEvent.ShipPlaced ->
                if (event.player == perspective) writeLine("place-ship: ${event.ship.describe()}")

            is GameEvent.ShotResolved -> {
                val kind = if (event.shooter == perspective) "shot" else "enemy-shot"
                writeLine("$kind: pos=${event.shot.position.describe()} result=${event.shot.describeResult()}")
            }

            is GameEvent.GameFinished -> writeSummary(event.result)
            is GameEvent.FirstShooterDrawn, is GameEvent.InvalidMove -> Unit
        }
    }

    private fun writeSummary(result: GameResult) {
        val own = result.summary(perspective)
        val enemy = result.summary(perspective.opponent)
        val outcome = if (result.winner == perspective) "win" else "loss"
        writeLine("game-over: result=$outcome total-shots=${own.shots} enemy-total-shots=${enemy.shots}")
        for (ship in enemy.fleet) writeLine("enemy-ship: ${ship.describe()}")
        out.flush()
    }

    private fun writeLine(text: String) {
        out.write(TIME_FORMAT.format(LocalTime.now(clock)))
        out.write(" ")
        out.write(text)
        out.write("\n")
    }

    companion object {
        private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
        private val FILE_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

        /** `ships-game-yyyyMMdd-HHmmss.log`, or `ships-game-yyyyMMdd-HHmmss-<suffix>.log` for batches. */
        fun fileName(startedAt: LocalDateTime, suffix: String? = null): String =
            "ships-game-${FILE_TIME_FORMAT.format(startedAt)}${suffix?.let { "-$it" }.orEmpty()}.log"
    }
}
