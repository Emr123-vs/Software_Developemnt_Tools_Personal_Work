# Project record

This is the running record the brief asks for: decisions and their reasons, what was done,
and the state of each piece of the toolchain. It is written as the work happened.

**Note on schedule.** The work was carried out in a single condensed session on 5 December
2026 with an AI pair programmer, rather than spread across Weeks 2-6. The record below is
therefore ordered by work package and timestamped by the session, and the module's planned
week is given for each package so that it can be compared with the schedule in the brief. No
entry claims a date on which the work did not happen.

## Environment

| Item | Value |
| --- | --- |
| OS | Windows 11 (x86-64) |
| JDK | Microsoft OpenJDK 17.0.9 |
| Gradle | 8.10.2 (wrapper, `bin` distribution) |
| Kotlin | 2.0.21 |
| Test framework | JUnit 5.11.3 with `kotlin-test` |
| Coverage | JaCoCo 0.8.12 |
| Analysis | Detekt 1.23.7 |
| Git | 2.4x for Windows |

## Log

### 2026-12-05, 16:15 — Scope and domain (planned Week 2)

**Decision.** Reading-list manager, not the expense tracker. Reason: ISBN validation gives the
domain a real invariant with an external specification, and a reading queue gives the
priority-queue requirement a purpose that is visible from the command line.

**Decision.** Command name `readinglist`, one flat package per layer
(`cli`, `domain`, `index`, `store`). Reason: the layering is the architecture note's subject,
so it should be visible in the directory listing.

**State.** No code. Toolchain check: JDK 17 present, Gradle absent and must be bootstrapped
with the wrapper.

### 2026-12-05, 16:20 — Build baseline (planned Week 3)

**Decision.** Gradle 8.10.2 wrapper, committed; Kotlin 2.0.21 pinned; `jvmToolchain(17)`;
`allWarningsAsErrors = true`. Reason: a clean-clone build is a marked criterion, and a warning
that is allowed to live becomes a warning nobody reads.

**Decision.** JaCoCo verification rule (80% line / 70% branch) wired into `check`. Reason: a
coverage *report* is information; a coverage *gate* is a decision.

**Problem and resolution.** Gradle's file-watching daemon cannot start in the sandboxed build
environment (`Couldn't open current thread, error = 5`). Built with `--no-watch-fs` and
`--no-daemon`. This is an environment quirk, not a project setting; the wrapper is unchanged
and builds normally on an ordinary machine.

**State.** `./gradlew` present, `build.gradle.kts` and `settings.gradle.kts` in place.

### 2026-12-05, 16:40 — Domain values, PR #1 (planned Week 4)

**Decision.** `Isbn` performs the real checksum (modulus 11 for ISBN-10, alternating weights
for ISBN-13) rather than a shape check. Reason: a wrong check digit is exactly the mistake a
human makes when typing an ISBN, and it is invisible to a regex.

**Decision.** `Isbn.asIsbn13()` normalises ISBN-10 to ISBN-13 for comparison and duplicate
detection. Reason: the same book has two valid ISBNs; without normalisation the shelf accepts
it twice. This was found by a failing end-to-end test (`show` by ISBN-10 did not resolve).

**Decision.** `Book` is immutable; every change produces a copy. Reason: the aggregate can then
guarantee that no caller holds a mutated object that the index does not know about.

**State.** `domain/{Errors,Isbn,Book}.kt`, 20 tests.

### 2026-12-05, 16:55 — Index structures, PR #2 (planned Week 4)

**Decision.** Hand-written inverted index with a reverse token map, a prefix trie, and an
access-ordered `LinkedHashMap` recent cache. Reason: three questions — "which books contain
this term", "which terms start with this fragment", "what did I just look at" — each answered
in better than linear time, each with its own tests.

**Problem and resolution.** A first version of the index kept stale postings when a book was
edited. Fixed by re-indexing on every `put` and by tracking the token set per book, which also
lets the trie drop tokens that no longer exist.

**State.** `index/{Tokenizer,InvertedIndex,Trie,RecentCache}.kt`, 31 tests, 100% line coverage
of the package.

### 2026-12-05, 17:10 — Library aggregate, PR #3 (planned Week 4)

**Decision.** All lifecycle rules live in `Library`, not in the CLI. Reason: `import` must obey
the same rules as `add`, and the only way to guarantee that is to have one owner.

**Decision.** `finish` requires `reading`; `rate` rejects a book that was never started;
`abandon` is legal only for open books. Reason: each rule is a statement about the domain that
can be tested without a process, and each produces a message that names the book and the reason.

**State.** `domain/Library.kt` (400 lines, 34 tests). `stats` uses `TreeMap` so months and tags
come out ordered without a second sort.

### 2026-12-05, 17:30 — Persistence, PR #4 (planned Week 5)

**Decision.** Hand-written JSON codec instead of `kotlinx.serialization`. Reason: no compiler
plugin, no runtime dependency, and strict failure modes that are easy to test (trailing comma,
unquoted key, fractional number).

**Decision.** Atomic write: temporary file plus `ATOMIC_MOVE`, fallback to `REPLACE_EXISTING`.
Reason: a crash during save must not truncate the shelf.

**Decision.** `schemaVersion` is checked and a newer file is refused. Reason: silently dropping
unknown fields is how data is lost.

**Problem and resolution.** A book with an invalid ISBN inside a valid document surfaced as a
validation error rather than a storage error. Fixed by wrapping domain failures in
`AppException.Storage` with the book number, because the file is what is wrong.

**State.** `store/{Json,LibraryCodec,LibraryStore,CsvFormat}.kt`, 55 tests.

### 2026-12-05, 17:50 — CLI, PR #5 (planned Week 5)

**Decision.** Two-stage parsing: `RawArguments` tokenises, `CommandParser` validates against a
per-command option set. Reason: `--titel` must be an error, not an ignored token, and a
tokeniser that knows the commands would be untestable in isolation.

**Decision.** Value-less flags (`--suggest`, `--yes`, `--help`, `--version`) are declared in the
tokeniser. Reason: `search cle --suggest` and `add --title Clean` are indistinguishable until
the next token is inspected; the declared set resolves the ambiguity without a grammar library.

**Decision.** Exit codes 2/3/4/5 for usage, validation, not-found and storage. Reason: the
tests assert on the contract, and a script can distinguish "you typed it wrong" from "the file
is corrupt".

**Problem and resolution.** A test asserted that `--suggest query` was a flag followed by a
positional; the tokeniser read `query` as the flag's value. The declared-flag set fixed it, and
the test now covers the ambiguous form explicitly.

**State.** `cli/{RawArguments,Command,CommandParser,Renderer,HelpText,Main}.kt`, 69 tests,
209 overall.

### 2026-12-05, 18:20 — Tests, coverage and analysis (planned Week 5)

**Decision.** Tests at three levels: value objects and structures in isolation, the aggregate
against a frozen `Clock` and deterministic ids, and the CLI end to end through `CliRunner` with
a temporary data file.

**Problem and resolution.** Detekt initially reported 73 findings. Most were formatting
(ktlint) and were auto-corrected once during development; the rest were resolved in code
(complexity, return counts, condition complexity, exception causes) or by a documented threshold
change in `config/detekt/detekt.yml`. `autoCorrect` is off in the committed build.

**State.** `./gradlew check` green: 209 tests, 93.1% line, 79.2% branch, detekt zero findings.

### 2026-12-05, 18:45 — Documentation and release (planned Week 6)

**Decision.** README carries the instructions and the reflection; `docs/architecture.md` the
decisions; `docs/static-analysis.md` the analysis reasoning; `docs/report/report.md` the
submitted report (exported to PDF).

**State.** Tag `v1.0.0` on `main`; report exported; demonstration script rehearsed.

## Toolchain state at submission

| Piece | State | Evidence |
| --- | --- | --- |
| Repository | `main` protected by convention, five PRs merged with `--no-ff` | `git log --graph`, `docs/pull-requests/` |
| Build | wrapper committed, versions pinned, clean-clone build | `./gradlew build` |
| Application | 17 sub-commands, validation, persistence, index, trie, queue | `--help`, manual run |
| Tests | 209 tests, run by the build | `build/reports/tests/test/index.html` |
| Coverage | 93.1% line, 79.2% branch, gated in `check` | `build/reports/jacoco/test/html/` |
| Analysis | detekt, zero findings, no baseline, no suppressions | `build/reports/detekt/detekt.html` |
| Docs | README, architecture, branching model, analysis, report | `README.md`, `docs/` |
| Release | annotated tag `v1.0.0` | `git tag -n` |
