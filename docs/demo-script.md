# Ten-minute demonstration

The brief asks for a live demonstration in which the build, the tests and the analysis are run
in front of the examiner, followed by questions. This is the script, with the timing that keeps
it inside ten minutes.

## 0. Before the session (do not count)

```bash
java -version                  # JDK 17
git status                     # clean, on tag v1.0.0
```

Have a scratch data file ready:

```bash
export DEMO=/tmp/readinglist-demo.json
rm -f $DEMO
alias rl='build/install/readinglist/bin/readinglist'
```

## 1. The build, from clean (2:00)

```bash
./gradlew clean build
```

Narration while it runs: the wrapper is committed, versions are pinned, `build` runs
compilation, 209 tests, the JaCoCo report, the 80/70 coverage gate and detekt with
`maxIssues: 0`. Point at `gradle/wrapper/gradle-wrapper.properties` and
`build.gradle.kts` for the pins.

## 2. Tests (2:00)

```bash
./gradlew test
open build/reports/tests/test/index.html
```

Show one domain test and one end-to-end test, and say what each would catch:

- `LibraryTest.finishing a book that was never started is rejected` — the transition rule;
- `CliEndToEndTest.a duplicate isbn is refused with a validation exit code` — the contract
  between the layers and the exit code.

## 3. Coverage gate (1:30)

```bash
./gradlew jacocoTestReport
open build/reports/jacoco/test/html/index.html
./gradlew jacocoTestCoverageVerification
```

State the numbers: 93.1% line, 79.2% branch. Point out that the gate is wired into `check`, so
a drop below 80% fails the build — the report is not decoration.

## 4. Static analysis (1:30)

```bash
./gradlew detekt
open build/reports/detekt/detekt.html
```

Say: zero findings, no baseline, no `@Suppress`; the two relaxed thresholds are named in
`config/detekt/detekt.yml` with the reason, and `docs/static-analysis.md` lists all of them.

## 5. The application (2:30)

```bash
rl --data $DEMO add --title "Clean Code" --author "Robert C. Martin" \
   --isbn 978-0-13-235088-4 --tag craft --pages 464
rl --data $DEMO add --title "Introduction to Algorithms" \
   --author "Thomas H. Cormen" --isbn 9780262033848 --tag theory --pages 1292
rl --data $DEMO list
rl --data $DEMO search craft --suggest
rl --data $DEMO start 1 && rl --data $DEMO finish 1 --rating 5
rl --data $DEMO queue --by pages
rl --data $DEMO stats
```

Then the error paths, which are the point:

```bash
rl --data $DEMO add --title "Clean Code" --author "Robert C. Martin" --isbn 0132350882
# -> error: 'Clean Code' is already on the shelf with ISBN 0-13-235088-2   (exit 3)
rl --data $DEMO finish 2
# -> error: 'Introduction to Algorithms' has not been started; use 'start' first  (exit 3)
rl --data $DEMO show nonsense
# -> error: no book matches 'nonsense'   (exit 4)
echo $?    # show the exit code a script would read
```

## 6. Repository history (1:00)

```bash
git log --graph --oneline --decorate
git tag -n
```

Five feature branches, five merge commits with `--no-ff`, one release tag. Each PR description
is in `docs/pull-requests/`, each week of decisions in `docs/project-record.md`.

## Likely questions, and the short answers

- **Why not SQLite?** A driver plus SQL to store one list; the JSON document is human-editable
  and the atomic write gives the only durability property this application needs.
- **Why a hand-written JSON parser?** To avoid a compiler plugin for twelve fields, and because
  strict failure modes (trailing comma, unquoted key) are testable in a way a library's are not.
- **What happens if two processes run at once?** The second overwrites the first's save. Stated
  as a limitation; the fix is a lock file, not a redesign.
- **Why are 20% of branches uncovered?** Defensive branches that a correct caller cannot reach
  (malformed internal state, unreachable JSON shapes). The gate is on lines at 80% because line
  coverage is the honest signal at this size.
- **What would you do with another week?** Persist the recent list on the book (an `openedAt`
  timestamp) instead of a session cache, and add property-based tests for the ISBN round trip.
