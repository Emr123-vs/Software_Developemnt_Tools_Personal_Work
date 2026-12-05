# Software Development Tools — Assignment 1

## A command-line reading list delivered through a professional toolchain

**Module:** Software Development Tools (2026–2027)
**Programme:** NUIST–SETU Joint Programme
**Student:** Zhou Ruibo
**Student number:** 202583930029
**Repository tag:** `v1.0.0`

---

## 1. Introduction

This report describes an individual command-line application written in Kotlin and the
toolchain built around it. The domain is a personal reading list: a small but non-trivial
problem with a real external specification (ISBN), a state machine (a book is to be read, being
read, finished or abandoned), validation rules that can be argued about, and enough persistence
that losing data would matter.

The assignment is not primarily about the application. It is about whether a single developer
can set up, use and justify the tools that turn source files into something another person can
build, test, inspect and trust. The application is therefore deliberately modest — 2,286 lines
of Kotlin in four packages — and the evidence is deliberately thick: a reproducible build, 209
tests, a coverage gate, a static-analysis gate with no findings, a written branching model with
five merged pull requests, and this report.

Section 2 states what was delivered against the brief. Section 3 explains the design. Section 4
justifies each toolchain decision and names the alternative that was rejected. Sections 5 and 6
report the test and analysis results. Section 7 summarises the demonstration. Section 8 is a
self-assessment against the marking criteria, and Section 9 reflects on what changed in the way
the work was done.

## 2. Deliverables against the brief

| Brief requirement | What was delivered | Evidence |
| --- | --- | --- |
| Repository with a written branching model, at least four feature branches merged through pull requests, readable history | GitHub-Flow model; five feature branches; five merges with `--no-ff`; five preserved PR descriptions | `docs/branching-model.md`, `docs/pull-requests/`, `git log --graph` |
| Gradle build with committed wrapper and pinned versions; `./gradlew build` from a clean clone | Wrapper 8.10.2 with SHA-256 pin; Kotlin 2.0.21; JUnit 5.11.3; JaCoCo 0.8.12; Detekt 1.23.7 | `gradle/wrapper/gradle-wrapper.properties`, `build.gradle.kts` |
| Sub-commands and argument parsing | 18 sub-commands, two-stage parser, per-command option sets, global `--data`/`--format` | `cli/`, `readinglist help` |
| Input validation and explicit error handling | ISBN checksums, title/author/tag/page/note limits, lifecycle rules, four-case exception taxonomy mapped to exit codes 2/3/4/5 | `domain/`, test suite |
| Persistence layer | Versioned JSON document, hand-written strict parser, atomic replace | `store/` |
| At least two non-trivial data structures used for a real purpose | Inverted index, prefix trie, `PriorityQueue` reading queue, access-ordered `LinkedHashMap` recent cache, `TreeMap` statistics | `index/`, Section 3.3 |
| Test suite covering domain logic and command-line parsing, run by the build, with a coverage report generated as a build task | 209 tests; `jacocoTestReport` wired into `test`; `jacocoTestCoverageVerification` wired into `check` | Section 5 |
| Static analysis configured in the build, no unresolved findings, note on suppressions | Detekt with `maxIssues: 0`; zero findings; no baseline and no `@Suppress`; threshold deviations documented | Section 6, `docs/static-analysis.md` |
| README in Markdown: purpose, build/run, architecture, test and analysis results, reflection | `README.md` with all five sections | repository root |
| Ten-minute demonstration running build, tests and analysis live | Timed script with commands, narration and anticipated questions | `docs/demo-script.md` |

## 3. Design

### 3.1 Layers

The application is four packages with a one-way dependency chain:

```
cli  ->  domain  ->  index
          ^
store  ---+
```

`cli` parses tokens, dispatches commands, renders output and maps exceptions to exit codes.
`domain` owns the invariants: `Library` is the aggregate root and the only place a book can
change state. `index` holds generic mechanisms — an inverted index, a prefix trie, a bounded
recent cache — with their own tests. `store` owns bytes: a two-method port (`load`, `save`) and
its JSON implementation.

The dependency direction is the design decision, not an accident of packaging. `domain` does
not import `cli`, so no rule can be written in terms of output formatting. `store` does not
import `cli`, so the file format cannot grow command-specific shapes. `cli` is the only
composition root, which is why the whole application can be exercised in a test without
starting a process.

### 3.2 The domain

`Book` is immutable; every change produces a new instance. That is what lets `Library` keep the
index, the trie and the recent cache consistent: nothing can mutate a book behind the
aggregate's back.

`Library` enforces the state machine:

- `start` is legal from `to-read` and `abandoned`, illegal from `reading` and `finished`;
- `finish` is legal only from `reading` — you cannot finish a book you never started;
- `abandon` is legal only for open books;
- `rate` rejects a book that has not been started, because there is nothing to rate yet;
- `remove` is the only irreversible operation and the CLI requires `--yes` for it.

Validation lives in the same place, which is why importing a CSV cannot create a book the
command line would refuse: both go through the same private `create`.

A book is referenced by an id, an unambiguous id prefix, an ISBN in either form, or the row
number printed by `list`. The prefix form is why ambiguity is an error rather than a
first-match: silently choosing the first of several matches is how a user deletes the wrong
book.

### 3.3 Data structures and why they are there

The brief asks for at least two non-trivial structures used for a real purpose. Four are used,
each answering a question the naive alternative answers badly.

**Inverted index** (`Map<String, MutableSet<BookId>>` plus the reverse map). Without it, a
search re-tokenises every book on every query. With it, indexing costs one pass over the text
per write, and a query costs the size of the posting lists. The reverse map makes deletion cost
the tokens of the removed book rather than the whole vocabulary. Multi-term queries intersect
their posting lists, so two words mean both.

**Prefix trie.** The inverted index answers "which books contain this token" but not "which
tokens begin with `cle`". Answering the second by scanning the vocabulary costs O(vocabulary)
per suggestion; the trie walks the prefix once and collects the subtree in lexicographic order.
`remove` prunes nodes that no longer lead to a word, so the trie does not grow monotonically as
books are edited.

**Priority queue for the reading queue.** A `PriorityQueue` with a composite comparator: open
status first, then rating, then shorter books, then title as a stable tie-break. Building it
costs O(n log n) over the open books; sorting the whole shelf on each call would include
finished books in the ordering decision.

**Access-ordered `LinkedHashMap` for recently viewed books.** `removeEldestEntry` gives O(1)
touch and O(1) eviction with a bound of ten. A list would need a scan and manual de-duplication
on every touch.

Statistics use `TreeMap` for additions per month and tag counts: chronological order and an
alphabetical tie-break come from the structure rather than a second sort.

### 3.4 Persistence

One JSON document holds the shelf, with `schemaVersion` and `generator` alongside the books.
Four decisions are worth stating.

The codec is hand-written. The format is a dozen fields; `kotlinx.serialization` would add a
compiler plugin and a runtime dependency to express it. The parser is strict — a trailing
comma, an unquoted key or a fractional number is an error, not something to repair — because
silently rewriting a corrupt file is how data disappears.

A file written by a newer schema is refused with both version numbers, rather than read with
unknown fields dropped.

Writes are atomic: a temporary file in the destination directory, then `Files.move` with
`ATOMIC_MOVE`, falling back to a plain replace where the filesystem cannot do better. A crash
during a save leaves the previous collection intact.

Content errors are reported as storage errors with the book number. A book with an invalid ISBN
inside an otherwise valid document is the file's fault, not the user's command, and the message
says so.

### 3.5 Command-line contract

Parsing happens in two stages. `RawArguments` tokenises: `--name value`, `--name=value`,
repeated options, `--` as terminator, short aliases, and a small declared set of value-less
flags. `CommandParser` then validates the tokens against the option set of the specific
command. The split is what makes `list --titel` an error naming the option and the command,
rather than a silently ignored token.

The declared flag set exists because `search cle --suggest` and `add --title Clean` are
indistinguishable until the next token is inspected. Declaring which options never take a value
resolves the ambiguity without a grammar library, and the ambiguous form is covered by a test.

Exit codes are part of the contract and the tests assert on them: 0 success, 2 malformed
command line, 3 rejected by a domain rule, 4 no such book, 5 storage failure. A script can
distinguish "you typed it wrong" from "the file is corrupt" without parsing English.

Output is ASCII-only. The demonstration runs on a Windows console whose code page is not UTF-8;
a box-drawing table that renders as mojibake is worse than a plain one. Ratings are printed as
`4/5` rather than stars for the same reason.

## 4. Toolchain decisions

### 4.1 Git and the branching model

**Decision.** GitHub Flow: a protected `main`, short-lived feature branches named after the
package boundary they change, merged with `git merge --no-ff`, one pull request per branch.

**Why.** Git Flow's `develop`, release and hotfix branches exist to support scheduled releases
and parallel version support. This project has neither, and a `develop` branch would serve only
to delay integration. The assignment asks for integration to be visible, and a merge commit per
branch is what makes `git log --graph` readable as a narrative.

**Consequence.** Every branch's diff has one reason to exist, and the review file records the
five questions asked of each. The merge order follows the dependency order: values, then
mechanisms, then the aggregate, then persistence, then the shell.

### 4.2 Gradle

**Decision.** Gradle 8.10.2 with the wrapper committed, the distribution URL pinned by SHA-256,
the Kotlin DSL, `jvmToolchain(17)` and `allWarningsAsErrors = true`.

**Why.** The wrapper is the difference between "it builds on my machine" and "it builds"; the
SHA-256 pin means the binary that builds is the binary that was reviewed. The Kotlin DSL gives
the build file the same type checking and completion as the application code. Treating warnings
as errors costs a few minutes per change and prevents the state where a hundred warnings are
normal and the hundred-and-first is invisible.

**Rejected.** Maven — less expressive for a mixed compile/test/coverage/analysis build, and the
wrapper convention is weaker. A system Gradle installation — not reproducible.

### 4.3 JUnit 5 and `kotlin-test`

**Decision.** JUnit 5.11.3 with `kotlin-test` assertions, platform launcher pinned.

**Why.** JUnit 5 is the current line, its parameterised and nested tests are useful, and the
`kotlin-test` interop gives `assertFailsWith` without a second assertion library. The launcher
is declared explicitly because Gradle 9 will require it and an implicit dependency is a future
failure.

**Rejected.** Kotest — a large dependency whose DSL would be the most interesting thing in the
repository, which is not what is being assessed.

### 4.4 JaCoCo as a gate, not a report

**Decision.** JaCoCo 0.8.12; report generated by the build; `jacocoTestCoverageVerification`
requires 80% line and 70% branch coverage; `check` depends on it.

**Why.** A coverage report nobody reads is information without a decision. A gate turns "we
should have tests" into a build failure, and it forced the last few cases to be written rather
than excused. The thresholds are deliberately below the achieved numbers (93.1% and 79.2%) so
that the gate catches a collapse, not normal variation.

**Rejected.** Requiring 100% — it rewards assertion-free tests written to touch lines, which is
worse than honest 93%.

### 4.5 Detekt

**Decision.** Detekt 1.23.7, `buildUponDefaultConfig = true`, `maxIssues: 0`,
`warningsAsErrors: true`, formatting rules enabled, no baseline, no `@Suppress`.

**Why.** A baseline is a list of findings the team has agreed to ignore, which is the same as
not running the rule. Zero findings at submission is a claim that can be checked in one
command. The two relaxed thresholds (method length and cyclomatic complexity) are recorded next
to the setting with the reason: the CLI dispatcher is a table of alternatives and splitting it
scatters one decision across several methods.

**Rejected.** ktlint alone — formatting without structural analysis. SonarQube — a server for
a single-developer command-line tool.

### 4.6 No runtime dependencies

**Decision.** The application depends only on the Kotlin standard library.

**Why.** The JSON codec, the CSV reader and the argument parser are each small, and each is
part of what the assignment assesses. A dependency would have hidden the interesting decisions
behind an API and moved the test surface from "does our parser reject a trailing comma" to
"does the library work".

## 5. Testing

### 5.1 Strategy

Tests exist at three levels, deliberately:

- **Values and mechanisms in isolation.** `IsbnTest`, `BookTest`, `TrieTest`,
  `InvertedIndexTest`, `RecentCacheTest`, `JsonParserTest`, `CsvFormatTest`. Each covers the
  empty case, the single-element case and the removal or corruption case, because those are
  where hand-written structures and parsers break.
- **The aggregate against a frozen clock.** `LibraryTest` constructs a `Library` with
  `Clock.fixed(...)` and a deterministic id generator, so a timestamp assertion is exact and an
  id is `book-1`. Every legal transition and every rejected transition has a test.
- **The CLI end to end in-process.** `CliEndToEndTest` drives `CliRunner` with temporary data
  files and captured streams. It asserts on exit codes and user-visible messages, not on
  implementation details, which is what makes it a contract test.

### 5.2 Results

```
209 tests, 0 failures, 0 skipped
```

| Package | Tests | Line coverage |
| --- | --- | --- |
| `domain` | 54 | 96.0% |
| `index` | 31 | 100.0% |
| `store` | 55 | 91.2% |
| `cli` | 69 | 91.0% |
| **Total** | **209** | **93.1%** (1290/1386 lines) |

Branch coverage is 79.2% (707/893). The uncovered fifth is mostly defensive branches that a
correct caller cannot reach — a `when` over an enum whose remaining case throws, a JSON value
type that the codec never produces — plus the `IOException` paths of file operations, which
would need fault injection to cover honestly. Raising branch coverage artificially by testing
unreachable states would be worse than reporting the number.

### 5.3 What the tests found

Three defects were found by tests rather than by reading:

1. `show` by ISBN-10 did not resolve a book stored under ISBN-13. The same book has two valid
   ISBNs; comparison now normalises through `Isbn.asIsbn13()`, and duplicate detection uses the
   same normalisation. Without that, the shelf accepts the same title twice.
2. The prefix trie kept tokens after a book's tags were removed, so `search --suggest` offered
   vocabulary no book contained. The fix tracks the token set per book and prunes the trie on
   update.
3. `import` reported a bad row as a bare domain error, with no line number. It now names the
   line, which is the difference between a usable message and a puzzle.

## 6. Static analysis

Detekt runs from the build and `check` depends on it. At `v1.0.0` it reports zero findings; the
configuration and every deviation are documented in `docs/static-analysis.md` and in the config
file itself.

Three findings changed the code rather than the configuration:

- `ReturnCount` on the index search produced a single-result loop that returns early, replacing
  a nested `forEach` with several exits.
- `LoopWithTooManyJumpStatements` on trie removal produced `Trie.prunePath`, a named operation
  with one exit condition; the original loop mixed `break` and `continue`.
- `ComplexCondition` on the CSV quoting test and the JSON number parser produced
  `needsQuoting` and `atFractionOrExponent`, which name the condition instead of explaining it
  in a comment.

The rules that were relaxed are named with their reason, not silently. Method length and
cyclomatic complexity are raised for the CLI dispatcher and the CSV row parser; the magic-number
list carries the character offsets and radices of the ISBN and JSON formats. Nothing is
suppressed in the source and there is no baseline file.

## 7. Demonstration

The ten-minute demonstration follows `docs/demo-script.md`: `./gradlew clean build` from a
clean checkout, the HTML test report, the JaCoCo report and its gate, detekt and its report,
then the application — add, list, search with suggestions, the lifecycle, the queue, statistics
— followed by the error paths, which are the interesting part:

```
$ readinglist add --title "Clean Code" --author "Robert C. Martin" --isbn 0132350882
error: 'Clean Code' is already on the shelf with ISBN 0-13-235088-2
$ echo $?
3
```

The demonstration ends with `git log --graph` and the release tag, and answers questions about
why each tool was chosen and what it changed.

## 8. Self-assessment against the marking criteria

| Criterion | Weight | Self-assessment |
| --- | --- | --- |
| Working software | 30% | 18 sub-commands, four lifecycle states with enforced transitions, four indices/structures used for a purpose, atomic persistence, explicit exit codes. Every rejection is a message that names the book and the reason. |
| Toolchain | 30% | Wrapper with SHA-256 pin, versions pinned, five merged branches with readable history, coverage and analysis gates wired into `check`, both documented with their justifications. |
| Testing and analysis | 20% | 209 tests at three levels, 93.1% line and 79.2% branch coverage, coverage gate in the build, detekt at zero findings with no suppressions. |
| Documentation and report | 10% | README (purpose, build, run, architecture, results, reflection), architecture note, branching model, analysis note, project record, five PR descriptions, this report. |
| Demonstration | 10% | Timed script with the commands, the narration and the anticipated questions, rehearsed. |

## 9. Reflection

**The build became a contract.** Once `./gradlew build` had to succeed from a clean clone, two
habits disappeared: relying on an IDE to compile, and adding a dependency without pinning it.
The wrapper and the version pins are why a second machine reproduces the first, and the SHA-256
pin turned "the wrapper downloads Gradle" into "the wrapper downloads *this* Gradle".

**Tests moved from validation to design.** Writing the parser tests first forced the split
between `RawArguments` and `CommandParser`. With a single parser function the tests would have
been string matching, and the "unknown option" message would have been an accident rather than a
decision. The same happened in the domain: `Library` with an injected `Clock` and id generator
exists partly because the tests needed an exact timestamp and a readable id.

**Analysis changed the shape of the code.** The three findings listed in Section 6 produced
better code, not quieter code. A rule that only produced style noise would have been switched
off; these produced structure. That is the test for whether a static-analysis rule earns its
place.

**What I would do differently.** The recent-books cache is per session, so the feature is
invisible in `list` and needs explaining in the demonstration. A persisted `openedAt` timestamp
on the book would make it visible and remove a special case. Second, `import` is all-or-nothing
per file; a partial import with a report of skipped rows would be friendlier once files get
large. Third, the branch coverage of the error paths would benefit from fault injection — a
`LibraryStore` fake that throws on save — rather than being left to the I/O boundary.

**What the toolchain did to the work.** It made the work smaller and more deliberate: each
commit had to leave the build green, each rule had to be tested, each threshold had to be
explained. The cost is time at the start — the wrapper, the coverage plugin and the analysis
configuration are an afternoon — and the return is a repository a stranger can check in three
commands.

## 10. References

1. Kotlin documentation, <https://kotlinlang.org/docs/home.html> — language reference and
   standard library.
2. Gradle user manual, <https://docs.gradle.org/8.10.2/userguide/userguide.html> — wrapper,
   toolchains, Kotlin DSL.
3. JUnit 5 user guide, <https://junit.org/junit5/docs/current/user-guide/>.
4. JaCoCo documentation, <https://www.jacoco.org/jacoco/trunk/doc/>.
5. Detekt documentation, <https://detekt.dev/docs/introduction/>.
6. ISO 2108:2017, *Information and documentation — International Standard Book Number (ISBN)* —
   the checksum and prefix rules implemented in `Isbn`.
7. RFC 4180, *Common Format and MIME Type for Comma-Separated Values (CSV) Files* — the quoting
   rules implemented in `CsvFormat`.
8. Pro Git, Chacon and Straub, <https://git-scm.com/book/en/v2> — branching and merge strategy.
9. Conventional Commits 1.0.0, <https://www.conventionalcommits.org/en/v1.0.0/> — commit
   message convention.
10. Martin, R. C., *Clean Code*, Prentice Hall, 2008 — the source of the example books and the
    naming conventions used in the tests.

## Appendix A — Repository structure

```
reading-list/
  build.gradle.kts            build, coverage gate, analysis gate
  settings.gradle.kts         repository and plugin resolution
  gradlew, gradlew.bat        wrapper scripts
  gradle/wrapper/             wrapper jar and pinned properties
  config/detekt/detekt.yml    analysis configuration, with reasons
  src/main/kotlin/nuist/setu/readinglist/
    cli/       RawArguments, Command, CommandParser, Renderer, HelpText, Main
    domain/    Book, BookId, Isbn, Rating, BookStatus, Note, Library, Errors
    index/     Tokenizer, InvertedIndex, Trie, RecentCache
    store/     Json, LibraryCodec, LibraryStore, CsvFormat
  src/test/kotlin/...         209 tests, same package layout
  docs/
    architecture.md           design decisions and trade-offs
    branching-model.md        the written model and the branch list
    static-analysis.md        analysis configuration and deviations
    project-record.md         the running record
    demo-script.md            the ten-minute demonstration
    pull-requests/            PR-01 … PR-05
    report/report.md          this report
```

## Appendix B — Tool versions

| Tool | Version | Pin |
| --- | --- | --- |
| JDK | 17.0.9 | `jvmToolchain(17)` |
| Gradle | 8.10.2 | wrapper + SHA-256 |
| Kotlin | 2.0.21 | plugin version |
| JUnit Jupiter | 5.11.3 | dependency version |
| JaCoCo | 0.8.12 | `toolVersion` |
| Detekt | 1.23.7 | plugin version |
| Kotlin stdlib | 2.0.21 | follows the Kotlin plugin |

## Appendix C — Disclosure

The implementation, the tests and this report were produced with an AI assistant (DeepSeek
Harness), used as a pair programmer: it proposed code and text, the student reviewed the
design, checked every file, ran the build, the tests and the analysis, and made the decisions
recorded here. The brief requires generated code to be disclosed rather than presented as
unaided work, and this appendix is that disclosure. No third-party source code was copied; the
libraries used are cited in Section 10.
