# CLAUDE.md

Battleships game engine and bots in Kotlin, written as a recruitment task. The task spec is in
`../zadanie-rekrutacyjne.md`, the reference log in `../ships-game-20261119-195948.log` and the original
tournament contract in `../Bot.kt`. The organisers copy the bot into their own tournament engine, so
**the bot package must stay self-contained** (see "Hard constraints" below).

## Commands

Run from `battleships/`. On Windows use `./gradlew` in Git Bash or `gradlew.bat` in PowerShell.

```bash
./gradlew build                      # compile + tests + ktlintCheck: run before calling a change done
./gradlew test --tests '*GameEngineTest*'
./gradlew ktlintFormat               # autofix formatting
./gradlew run                        # one game, writes ships-game-yyyyMMdd-HHmmss.log into battleships/
./gradlew run --args="run --player1 probability --player2 posterior-mix --seed 42"
./gradlew run --args="simulate --games 1000 --parallel 4"   # win rates between two bots
./gradlew run --args="benchmark --games 500"                # shots-to-sink per bot x fleet layout
./gradlew run --args="bots"                                 # bot and fleet names
```

`tools/replay.html` replays a game log in the browser.

## Architecture

Packages are layered, and `ArchitectureTest` (Konsist) enforces the layers. Breaking them fails the build:

```
jd.mg.ships.tournament.api   tournament contract (Bot, Position, ShipPlacement, Shot, ...): depends on nothing
battleships.bot              bots: depend on api only, split into subpackages:
  .core                      shared building blocks: board model (BoardKnowledge, BotGeometry, PlacementTable),
                             fleet placement (FleetGenerators, RandomFleetPlanner), DensityScorer,
                             BotErrorListener (bots report recovered errors; cli logs them): depends on api
  .posterior, .probability   one package per bot: depend on core, never on each other
battleships.engine           rules, GameEngine, GuardedBot (timeouts), PlacementValidator: depends on api
battleships.log              GameLogWriter (log file format): depends on api, engine
battleships.cli              composition root: Main, Cli, BotRegistry, Simulation, Benchmark
```

- `GameEngine` is the referee. It never trusts the bots. It validates placements and shots,
  handles retries after invalid moves, enforces the 3-invalid-moves and 500 ms rules, draws the first
  shooter and alternates turns. It reports progress through `GameListener`/`GameEvent`.
- `GuardedBot` runs every bot call on a daemon thread with a timeout. A thrown exception counts as an
  invalid move, a timeout loses the game.
- `GameLogWriter` is a `GameListener` that writes from player 1's perspective.
- Bots: `ProbabilityBot` (placement density + exact enumeration late in the game) and `PosteriorBot`
  (Monte Carlo posterior over fleet layouts with a 100 ms budget per move, falls back to `DensityScorer`).
  Shared pieces live in `core`. A new bot gets its own subpackage. Every bot file
  must sit in a subpackage, because `ArchitectureTest` fails on files directly in `battleships.bot`.
  Cross-package `internal` works because the whole project is one module.
- `BotRegistry` maps CLI names to bot variants. Each bot gets its own seeded `Random`, so runs replay exactly with `--seed`.

## Hard constraints

- **Do not change `src/main/kotlin/jd/mg/ships/tournament/api/Bot.kt`.** It must match `../Bot.kt`
  byte for byte in package, names and signatures.
- **Bot classes need a public no-arg constructor.** Constructor parameters must keep their defaults.
- **`battleships.bot` imports only `jd.mg.ships.tournament.api.*` and the Kotlin stdlib.** No engine or
  CLI types and no third-party libraries. It must compile when copied alone next to `Bot.kt`.
- **A bot must never make an invalid move or exceed 500 ms per call.** Keep work under an explicit
  time budget and wrap risky logic in a fallback to a random available position.
- **The log format is a contract.** Match the reference log exactly: `HH:mm:ss.SSS` prefix,
  `place-ship` / `shot` / `enemy-shot` / `game-over` / `enemy-ship` lines, results `miss`, `hit`,
  `sunk ship-size=X`. Invalid moves are not logged. One `run` = one game = one log file.
- Bytecode targets JVM 17, so the bot runs on an older tournament runtime.

## Conventions

- Official Kotlin coding conventions, enforced by ktlint (`intellij_idea` style, 140 columns, see
  `.editorconfig`). Use the `kotlin-conventions` skill when writing or reviewing Kotlin here.
- Code, KDoc and identifiers are in English. Write KDoc for the *why*, not for restating the signature.
- Use `require`/`check`/`error` for preconditions. Use `internal` for helpers that are not part of a package's API.
- Tests use `kotlin.test` on JUnit 5. Bot tests may use the engine as a referee and `RandomBot` (test sources only).
  Seed randomness in tests so they are deterministic.
- Refactor in place. Do not copy the project elsewhere as a backup.

## Deliverables (from the task spec)

`battleships/` must contain `README.md` (how to run, **fully qualified tournament bot class**, list of
source files to copy: `Bot.kt` + `battleships/bot/{core,posterior}/` (9 files).
Only `bot/probability/` is not needed. If a new file becomes a dependency of `PosteriorBot`,
update the list. Benchmark-only helpers (`FleetProfile`, `PlannerFleetGenerator`) live in `cli`, not `bot`.), `AI_USAGE.md` (agent name
and 1–2 real examples: prompt, how the result was verified, what was kept or changed), at least one
`ships-game-*.log`, `src/` and `build.gradle.kts`.

## Tournament bot

**`battleships.bot.posterior.PosteriorBot`** built with its no-arg constructor (= CLI `posterior-mix`; default
player 1 in `run`). Chosen by `benchmark` (shots to sink the whole fleet, lower is better):

- seed 1, 200 fleets per layout, all bots: posterior-mix 50.35 / 49.58 / 49.43 (uniform / sequential / planner)
  vs probability 52.25 / 50.72 / 50.74; posterior-a and posterior-b fall in between.
- seed 2, 600 fleets per layout: posterior-mix-focus minus posterior-mix = −0.23 ± 0.26 / −0.13 ± 0.23 /
  −0.04 ± 0.23, which is not significant. The default variant was kept, so the no-arg constructor
  needs no change.

Keep `PosteriorBot`'s constructor defaults equal to the tournament configuration. If you change a
default, rerun the benchmark first.
