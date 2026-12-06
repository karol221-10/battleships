# Praca z agentem AI

**Agent:** Claude Code (Anthropic), rozszerzenie VS Code, model Claude Opus 5.5.

## Jak pracuję

- **Najpierw pytanie, potem kod.** Każę agentowi rozpisać opcje, decyzję podejmuję sam, a dopiero potem mówię „zrób”.
- **Każda teza musi mieć pomiar.** O wyborze strategii decyduje benchmark, a o tym, czy test działa, celowo
  wprowadzone naruszenie, a nie zielony build.
- **Trwała wiedza w repozytorium.** `CLAUDE.md` (polecenia, architektura, twarde ograniczenia z zadania)
  i skill `kotlin-conventions` sprawiają, że każda sesja zaczyna od tych samych zasad.

## Przykład 1: wybór strategii bota

**Polecenie.** Po pierwszym bocie (`ProbabilityBot`, mapa gęstości) agent wymienił jako możliwe ulepszenie
„dopasowanie rozkładu a priori do generatora przeciwnika”. Poprosiłem: *„rozwiń”*.

**Co zrobił agent.** Zamiast opisu napisał symulację dwóch generatorów floty: (A) wszystkie legalne układy
równie prawdopodobne, (B) statki stawiane po kolei losowo. W A statki częściej leżą przy krawędzi (37,8%
zajętych pól wobec 31,7%). Dodał też polecenie `benchmark`, w którym każdy bot strzela do tych samych flot.

**Jak sprawdzałem i co przyjąłem.**
- Bot liczący rozkład a posteriori przy założeniach A i B (`PosteriorBot`) zmierzony na macierzy boty × typy
  flot. Wariant z mieszanką A i B miał najlepszy najgorszy przypadek. **Przyjąłem** go, bo nie znamy bota
  organizatorów.
- Rozpoznawanie generatora przeciwnika w trakcie partii: agent zmierzył AUC 0,83 nawet przy odkrytej flocie,
  a informacja przychodzi za późno. **Odrzuciłem.**
- 1000 pełnych partii z `ProbabilityBot`: 61,6% ± 3 pp wygranych, 0 błędnych ruchów, ale najdłuższy ruch
  w zimnej JVM trwał 239 ms. **Zmieniłem** budżet losowania ze 150 na 100 ms.

## Przykład 2: test architektury, który naprawdę coś sprawdza

**Polecenie.** Bot ma dać się skopiować razem z samym `Bot.kt`, więc pakiet `bot` nie może zależeć od
silnika. *„Czy jest jakiś framework do testów architektonicznych?”*. Agent porównał Konsist i ArchUnit,
wybrałem Konsist, bo analizuje źródła Kotlina.

**Jak sprawdzałem.** Wymagam, żeby agent wprowadził celowe naruszenie (np. import silnika w bocie)
i pokazał, że test się wysypuje.
- Na stabilnym Konsist 0.18.1 test **przechodził mimo naruszenia**. Projekt używa więc 1.0.0-beta.1, a powód
  jest w komentarzu w `build.gradle.kts`.
- Raport pokazywał 3 testy zamiast 2: dwie wersje testu się nie kompilowały, a wynik pochodził ze starego
  raportu. Dopiero wersja, która się kompiluje, wykryła oba celowe naruszenia.

**Gdzie agent się mylił.** Na liście plików bota w README wpisał cały pakiet `bot`. Na *„Sprawdź konieczność
dla każdego pliku”* kompilował bota bez każdego pliku po kolei. Dwa okazały się zbędne, a kod używany tylko
przez benchmark trafił do `cli`.
