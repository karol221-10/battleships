# Statki: silnik gry i bot turniejowy

Implementacja gry w statki w Kotlinie: silnik z sędzią pilnującym zasad, zapis partii do logu,
narzędzia do porównywania botów i bot `PosteriorBot` przygotowany do turnieju.

## Bot turniejowy

| | |
|---|---|
| **Klasa** | `battleships.bot.posterior.PosteriorBot` |
| **Konstruktor** | publiczny, bez argumentów: `PosteriorBot()` (wszystkie parametry mają wartości domyślne, które są konfiguracją turniejową) |
| **Zależności** | tylko `jd.mg.ships.tournament.api` i biblioteka standardowa Kotlina, bez zewnętrznych bibliotek |
| **Bytecode** | JVM 17 |

### Pliki do skopiowania

Do uruchomienia bota potrzebne są pakiety `battleships.bot.core` i `battleships.bot.posterior` (9 plików)
oraz kontrakt `Bot.kt` w niezmienionej postaci:

```text
src/main/kotlin/jd/mg/ships/tournament/api/Bot.kt          kontrakt, identyczny z dostarczonym
src/main/kotlin/battleships/bot/posterior/PosteriorBot.kt  bot turniejowy
src/main/kotlin/battleships/bot/posterior/LayoutSampler.kt Monte Carlo po rozstawieniach floty przeciwnika
src/main/kotlin/battleships/bot/core/BoardKnowledge.kt     model planszy przeciwnika
src/main/kotlin/battleships/bot/core/BotGeometry.kt
src/main/kotlin/battleships/bot/core/PlacementTable.kt
src/main/kotlin/battleships/bot/core/DensityScorer.kt      strategia zapasowa
src/main/kotlin/battleships/bot/core/FleetGenerators.kt    rozstawianie własnej floty
src/main/kotlin/battleships/bot/core/RandomFleetPlanner.kt
src/main/kotlin/battleships/bot/core/BotErrorListener.kt   wymagany (typ parametru konstruktora); samo zgłaszanie błędów jest opcjonalne
```

Pakiet `battleships.bot.probability` (`ProbabilityBot`, drugi, słabszy bot używany lokalnie jako
przeciwnik i punkt odniesienia) nie jest potrzebny.

### Strategia

- **Strzelanie.** W każdej turze bot losuje tysiące pełnych rozstawień floty przeciwnika zgodnych ze
  wszystkim, co już wiadomo (pudła, trafienia, zatopione statki wraz z ich położeniem), i strzela w
  pole, które w tych rozstawieniach najczęściej jest zajęte. Rozstawienia są ważone mieszanką dwóch
  modeli generatora przeciwnika: „wszystkie legalne rozstawienia równie prawdopodobne” oraz „statki
  stawiane po kolei, każdy losowo spośród legalnych miejsc”, z wagą 60% dla drugiego modelu. Gdy losowanie da mniej niż 20 próbek,
  bot przechodzi na strategię zapasową `DensityScorer`: dokładne wyliczenie wszystkich rozstawień,
  jeśli zostało ich niewiele, a w przeciwnym razie gęstość możliwych pozycji statków.
- **Rozstawienie.** Bot wybiera (w przybliżeniu) równomiernie losowe legalne rozstawienie całej floty:
  200 przebiegów losowania Gibbsa (w każdym przebiegu każdy statek jest losowany na nowo), startując od
  rozstawienia stawianego statek po statku.
- **Bezpieczeństwo.** Obliczenia mają twarde budżety czasu (100 ms na losowanie, 150 ms na dokładne
  wyliczanie), więc ruch mieści się z zapasem w limicie 500 ms. Błąd w obliczaniu strzału kończy się
  strzałem w losowe dostępne pole, a planer floty ma własną ścieżkę awaryjną, więc bot nie wykonuje
  nieprawidłowych ruchów.

### Dlaczego ten bot

Wybór na podstawie `benchmark`: liczba strzałów potrzebnych do zatopienia całej floty (średnia ± 95% CI,
mniej = lepiej), te same floty dla każdego bota.

| bot | flota `uniform` | flota `sequential` | flota `planner` |
|---|---|---|---|
| **posterior-mix** (`PosteriorBot()`) | **50.35 ± 0.51** | **49.58 ± 0.45** | **49.43 ± 0.48** |
| posterior-mix-focus | 50.27 ± 0.48 | 49.02 ± 0.45 | 49.52 ± 0.47 |
| posterior-a | 50.70 ± 0.45 | 49.88 ± 0.46 | 49.90 ± 0.50 |
| posterior-b | 50.97 ± 0.52 | 49.20 ± 0.46 | 49.24 ± 0.46 |
| probability (`ProbabilityBot`) | 52.25 ± 0.58 | 50.72 ± 0.56 | 50.74 ± 0.53 |

Pomiar: 200 flot na układ, `--seed 1`. Dogrywka `posterior-mix` z `posterior-mix-focus` na 600 flotach
(`--seed 2`) dała różnice −0.23 ± 0.26, −0.13 ± 0.23 i −0.04 ± 0.23 strzału, czyli nieistotne. Wybrany
został więc wariant domyślny, który powstaje z konstruktora bez argumentów.

## Uruchomienie

Wymagania: JDK 17 lub nowszy. Gradle pobiera się sam przez wrapper.

```bash
./gradlew run          # Linux/macOS/Git Bash
gradlew.bat run        # Windows (cmd/PowerShell)
```

Jedno uruchomienie rozgrywa **jedną partię**: `PosteriorBot` (gracz 1) przeciwko `ProbabilityBot`
(gracz 2). Program wypisuje wynik i ziarno losowania. W katalogu projektu zapisuje log
`ships-game-yyyyMMdd-HHmmss.log` z perspektywy gracza 1, w formacie przykładowego logu
(`place-ship`, `shot`, `enemy-shot`, `game-over`, `enemy-ship`).

Pozostałe polecenia (argumenty przez `--args`):

```bash
./gradlew run --args="run --player1 posterior-mix --player2 probability --seed 42 --out logs"
./gradlew run --args="simulate --games 1000 --parallel 4"     # seria gier: procent wygranych, statystyki
./gradlew run --args="benchmark --games 200"                  # strzały do zatopienia floty, per bot i układ floty
./gradlew run --args="bots"                                   # dostępne boty i układy flot
./gradlew run --args="--help"
```

| opcja | polecenia | znaczenie |
|---|---|---|
| `--player1`, `--player2` | `run`, `simulate` | bot z listy `bots` (domyślnie `posterior-mix` i `probability`) |
| `--seed N` | wszystkie | ziarno: ta sama wartość odtwarza identyczny wynik (domyślnie losowe); zob. zastrzeżenie w sekcji *Jakość* |
| `--timeout-ms MS` | `run`, `simulate` | limit czasu na ruch (domyślnie 500) |
| `--out DIR` | `run` | katalog na log (domyślnie katalog projektu) |
| `--games N` | `simulate`, `benchmark` | liczba gier albo flot na układ (domyślnie 1000) |
| `--log-dir DIR` | `simulate` | zapisuje log każdej gry do tego katalogu (domyślnie bez logów) |
| `--parallel N` | `simulate` | liczba gier naraz; ziarna wszystkich gier są losowane z góry, więc kolejność gier nie wpływa na wynik (domyślnie 1; trzymaj wyraźnie poniżej liczby rdzeni) |
| `--shooters BOT,BOT` | `benchmark` | porównywane boty (domyślnie `posterior-mix,probability`) |
| `--fleets FLEET,FLEET` | `benchmark` | układy flot: `uniform`, `sequential`, `planner` (domyślnie wszystkie) |

Wyniki komend trafiają na standardowe wyjście, a ostrzeżenia i błędy (nieprawidłowe ruchy botów ze
stack trace, przegrane walkowerem, błędy poleceń) na standardowe wyjście błędów. Silnik zgłasza je
zdarzeniami `GameListener`, a błędy, po których bot sam przechodzi na prostszy ruch, bot zgłasza przez
`BotErrorListener` (interfejs bez zależności w `bot.core`); wypisuje je dopiero `cli`. W turnieju, przy
konstruktorze bezargumentowym, nikt ich nie słucha.

`tools/replay.html` to przeglądarkowy odtwarzacz logów: otwórz plik w przeglądarce i przeciągnij na niego log.

## Struktura

```text
src/main/kotlin/
├── jd/mg/ships/tournament/api/Bot.kt   kontrakt turniejowy (bez zmian)
└── battleships/
    ├── bot/                boty; zależą tylko od API
    │   ├── core/           wspólne dla botów: model planszy, rozstawianie floty, DensityScorer, BotErrorListener
    │   ├── posterior/      PosteriorBot (bot turniejowy)
    │   └── probability/    ProbabilityBot
    ├── engine/             zasady, GameEngine (sędzia), GuardedBot (limit czasu), walidacja rozmieszczenia
    ├── log/                GameLogWriter: format pliku logu
    └── cli/                punkt wejścia, wybór botów, symulacja, benchmark, ostrzeżenia na stderr
```

Zależności między pakietami: `api ← bot`, `api ← engine ← log`, a `cli` korzysta ze wszystkich.
Wewnątrz `bot`: `core ← posterior, probability`. Boty nie zależą od siebie
nawzajem. Zewnętrznych bibliotek może używać tylko `cli` (obecnie nie używa żadnej), więc silnik i bot
działają z samą biblioteką standardową Kotlina. Wszystkiego tego pilnuje `ArchitectureTest`.

Silnik nie ufa botom:
- sprawdza każde rozmieszczenie (plansza, nakładanie się, wspólne krawędzie, rozmiary floty) i każdy strzał,
- po nieprawidłowym ruchu daje temu samemu graczowi kolejną próbę, a trzy z rzędu oznaczają przegraną,
- każde wywołanie bota idzie w osobnym wątku z limitem 500 ms, a przekroczenie oznacza przegraną.

Decyzje tam, gdzie specyfikacja milczy:
- wyjątek rzucony przez bota (także w `onShotResult`) liczy się jako nieprawidłowy ruch,
- odpowiedź `null` od bota (możliwa w bocie napisanym w Javie) liczy się jako nieprawidłowy ruch,
- nieprawidłowe ruchy nie trafiają do logu, bo format logu ich nie przewiduje.

## Jakość

```bash
./gradlew build        # kompilacja + testy + ktlintCheck
./gradlew ktlintFormat # automatyczne formatowanie
```

- Testy (`kotlin.test`, JUnit 5) obejmują silnik, walidację rozmieszczenia, format logu, CLI, boty
  (pełne partie z silnikiem w roli sędziego, brak nieprawidłowych ruchów, limit czasu) i architekturę
  pakietów.
- Styl: oficjalne konwencje Kotlina, sprawdzane przez ktlint (`.editorconfig`).
- Losowość jest wstrzykiwana (`Random` z ziarnem), więc partie i testy są powtarzalne. Wyjątek: boty
  liczą w limicie czasu, więc na mocno obciążonej maszynie zdążą wylosować mniej i mogą wtedy oddać
  inny strzał. Silnik i rozstawienia flot są powtarzalne zawsze.
