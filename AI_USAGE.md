# Praca z agentem AI

**Agent:** Claude Code (Anthropic), rozszerzenie VS Code, model Claude Opus 5.5. Cały projekt powstał
w 8 sesjach: analiza zadania, silnik i symulator, boty, porządki w kodzie, architektura, konwencje,
dokumentacja oraz review i refaktor pod zasady SOLID.

## Jak pracuję

- **Najpierw pytanie, potem kod.** Zanim zlecę implementację, każę agentowi przeanalizować problem
  i rozpisać opcje (np. „Czy da się tu wykorzystać uczenie maszynowe?”, „Czy jest jakiś framework do
  testów architektonicznych?”). Decyzję podejmuję sam, a dopiero potem mówię „zrób”.
- **Każda teza musi mieć pomiar.** O wyborze strategii decyduje benchmark z przedziałami ufności,
  a nie opis agenta. O tym, czy test architektury działa, decyduje celowo wprowadzone naruszenie, a nie
  zielony build.
- **Weryfikuję wynik, nie raport.** Agent ma uruchomić build, testy i program. Sprawdzam, czy to, co
  pisze, zgadza się z kodem: listę plików do skopiowania sprawdziłem kompilacją bota w osobnym projekcie.
- **Trwała wiedza w repozytorium.** `CLAUDE.md` (polecenia, architektura, twarde ograniczenia z
  zadania, uzasadnienie wyboru bota) oraz skill `kotlin-conventions` z oficjalnymi konwencjami Kotlina
  sprawiają, że kolejne sesje zaczynają od tych samych zasad.

## Przykład 1: wybór strategii bota

**Polecenie.** Po pierwszym bocie (`ProbabilityBot`, mapa gęstości) agent wymienił jako możliwe
ulepszenie: „dopasowanie rozkładu a priori do generatora przeciwnika”. Poprosiłem: *„rozwiń”*.

**Co zrobił agent.** Zamiast samego opisu napisał symulację: 40 tys. flot z dwóch generatorów,
(A) wszystkie legalne układy równie prawdopodobne i (B) statki stawiane po kolei losowo. Wynik był inny,
niż sam zakładał: w A statki częściej leżą przy krawędzi (37,8% zajętych pól wobec 31,7% w B).
Potem dodał polecenie `benchmark`. Każdy strzelec strzela do **tych samych** flot, więc różnice
między botami mają wąskie przedziały ufności.

**Jak sprawdzałem.**
- Zapytałem, czy bot mógłby rozpoznawać generator przeciwnika w trakcie partii. Agent zmierzył, że
  nawet przy w pełni odkrytej flocie rozpoznanie ma AUC 0,83, a informacja przychodzi za późno.
  **Odrzuciłem** adaptację w trakcie gry.
- Kazałem zrobić bota liczącego rozkład a posteriori przy założeniach A i B (`PosteriorBot`)
  i zmierzyć macierz strzelcy × typy flot. Wariant z mieszanką A i B miał najlepszy najgorszy przypadek.
  **Przyjąłem** go, bo nie znamy bota organizatorów.
- *„Sprawdź na pełnych partiach przeciwko probability”*: 1000 partii, 61,6% ± 3 pp wygranych,
  0 błędnych ruchów, 0 przekroczeń czasu. Przy okazji wyszło, że najdłuższy ruch w zimnej JVM trwał
  239 ms. **Zmieniłem** budżet próbkowania ze 150 na 100 ms.
- Przed oddaniem powtórzyłem wybór: *„Wybierz najlepszą wg benchmarków wersję”*. Dwa najlepsze
  warianty dostały dogrywkę na 600 flotach. Różnica wyszła −0,23 ± 0,26 strzału, czyli nieistotna.
  **Wybrałem** wariant domyślny, bo tworzy go konstruktor bez argumentów, a tak tworzy bota turniejowy
  silnik.

**Odrzucone:** patrzenie o ruch naprzód. Agent sam ocenił zysk na dziesiąte części strzału
i zaproponował najpierw pomiar. Nie wdrożyłem tego.

## Przykład 2: architektura i test, który naprawdę coś sprawdza

**Kontekst.** Bot ma dać się skopiować do silnika turniejowego razem z samym `Bot.kt`, więc pakiet
`bot` nie może zależeć od silnika ani CLI. Chciałem, żeby pilnował tego test, a nie tylko dyscyplina.

**Polecenie.** *„Czy jest jakiś framework do testów architektonicznych?”*. Agent porównał Konsist
i ArchUnit. Wybrałem **Konsist**, bo analizuje źródła Kotlina, a nie bajtkod: *„Dobra, użyj Konsist”*.
Test sprawdza warstwy `api ← bot`, `api ← engine ← log`, a `cli` może korzystać ze wszystkich.

**Jak sprawdzałem.** Test architektury, który zawsze przechodzi, nic nie wart. Dlatego wymagam,
żeby agent wprowadził celowe naruszenie (np. import silnika w bocie) i pokazał, że test się wysypuje.
- Na stabilnej wersji Konsist 0.18.1 test **przechodził mimo naruszenia**, bo ta wersja nie zgłasza
  zależności od niezadeklarowanych warstw. Bez tej próby nie byłoby tego widać. Projekt używa więc
  wersji 1.0.0-beta.1, a powód jest w komentarzu w `build.gradle.kts`.
- Przy podziale bota na pakiety (`core`, `posterior`, `probability`) agent zauważył, że raport
  testów pokazuje 3 testy zamiast 2. Okazało się, że jego dwie pierwsze wersje testu się nie
  kompilowały, a wyniki pochodziły ze starego raportu. Dopiero wersja, która się kompiluje, przeszła
  na czystym kodzie i wykryła oba celowe naruszenia: zależność między botami i plik poza podpakietem.
- Agent zaproponował 5 pakietów bota i sam wskazał, że dla 8 plików to dużo. **Wybrałem** prostszą
  wersję z 3 pakietami.

## Przykład 3: review pod zasady SOLID i refaktor przez dwóch agentów

**Polecenie.** *„Przeanalizuj kod pod kątem zasad SOLID i długości metod”*, a po przeczytaniu analizy
*„Wprowadź poprawki, uruchom osobnych agentów”*.

**Co zrobił agent.** Analiza wskazała dwie za długie metody: losowanie rozstawienia w `LayoutSampler`
(62 linie, 4 poziomy zagnieżdżenia) i `Simulation.run` (51 linii). Do tego około 10 powtórzeń tej samej
operacji na maskach bitowych i zależność symulacji od singletonów. Poprawki podzielił między dwóch
agentów pracujących na rozłącznych plikach: jeden w pakiecie `bot`, drugi w `cli`.

**Jak sprawdzałem.**
- Refaktor bota nie mógł zmienić ani jednego strzału, bo wybór bota opiera się na benchmarku.
  Agent przed zmianami zapisał wyniki dla ustalonych seedów (oceny pól, próbki, floty), a po zmianach
  porównał je co do bitu. 7 kolejnych przebiegów było identycznych. Jeden wcześniejszy nie przeszedł
  i przyczyny nie ustalono. Najbardziej prawdopodobne są limity czasu w bocie na obciążonej maszynie,
  bo drugi agent w tym czasie budował projekt.
- Agent `cli` porównał wynik `simulate --seed 7` przed zmianami i po nich i wyszedł inny. Przyczyną nie był
  jego refaktor, tylko równoległe zmiany drugiego agenta w bocie. Potwierdził to testem, który na tym
  samym kodzie bota porównał starą i nową logikę symulacji: wyniki były identyczne.
- Końcowy build uruchomiłem od zera (`--rerun-tasks`) i bez równoległych procesów. Przy dwóch
  równoległych buildach testy limitu czasu w silniku chwilowo nie przechodziły.

## Gdzie agent się mylił i jak to wyłapałem

- **Błędna lista plików bota w README.** Agent wpisał cały pakiet `bot`. Zapytałem: *„Czemu tu jest
  potrzebny `ProbabilityBot.kt`?”*, a potem: *„Sprawdź konieczność dla każdego pliku”*. Agent
  kompilował bota bez każdego pliku po kolei. Dwa pliki okazały się zbędne, a kod używany tylko przez
  benchmark trafił do `cli`.
- **Wnioski ze starych wyników.** Dwa razy agent oglądał wynik, który nie pochodził z bieżącego kodu.
  Raz był to raport testów z wersji, która się nie kompilowała (zob. przykład 2). Drugi raz błąd w pliku z wynikami
  benchmarku zostawił stary proces Javy, który przeżył przerwanie zadania. Od tej pory przed
  wyciągnięciem wniosków sprawdzam, z którego przebiegu pochodzi wynik.

## Inne zastosowania, krócej

| Polecenie | Jak sprawdziłem | Wynik |
|---|---|---|
| „Przygotuj `tools/replay.html`” | otwarcie w Chrome (DevTools), log z celowymi błędami | przyjęte; odtwarzacz waliduje też logi z silnika (200 logów bez uwag) |
| „Przeprowadź review pod kątem konwencji nazewniczych”, „Podepnij ktlint” | `./gradlew check` | przyjęte; reguły spisane w skillu `kotlin-conventions` |
| „Komentuj tylko publiczne elementy” | kompilacja, przegląd diffu | przyjęte |
| „Czy zadanie jest zgodne z `zadanie-rekrutacyjne.md`?” | lista braków porównana z treścią zadania | na tej podstawie powstały `README.md`, ten plik i log partii |
