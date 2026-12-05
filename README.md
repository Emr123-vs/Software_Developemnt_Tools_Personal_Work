# reading-list

[![build](https://github.com/Emr123-vs/Software_Developemnt_Tools_Personal_Work/actions/workflows/build.yml/badge.svg)](https://github.com/Emr123-vs/Software_Developemnt_Tools_Personal_Work/actions/workflows/build.yml)

A command-line reading list for one person, written in Kotlin and delivered through a
reproducible Gradle build, a 209-test suite, a coverage gate and a static-analysis gate.

The application keeps a shelf of books: it records what you own, what you are reading, what
you thought of it, and what you meant to read next. It runs entirely in a terminal, keeps its
data in a single JSON file and never needs a server.

```
$ readinglist list
# | ID       | TITLE                      | AUTHORS                    | STATUS   | RATING | TAGS
--+----------+----------------------------+----------------------------+----------+--------+---------------
1 | 9f81d50e | Design Patterns            | Erich Gamma                | to-read  | -      | craft
2 | cfafea1b | Introduction to Algorithms | Thomas H. Cormen, Charl... | to-read  | -      | theory
3 | a11b0d1a | Clean Code                 | Robert C. Martin           | finished | 5/5    | craft,software
```

## Contents

- [Purpose and scope](#purpose-and-scope)
- [Requirements](#requirements)
- [Build](#build)
- [Run](#run)
- [Command reference](#command-reference)
- [Architecture](#architecture)
- [Data file](#data-file)
- [Tests and coverage](#tests-and-coverage)
- [Static analysis](#static-analysis)
- [Branching model](#branching-model)
- [Project record](#project-record)
- [Reflection: what the toolchain changed](#reflection-what-the-toolchain-changed)
- [Academic integrity and disclosure](#academic-integrity-and-disclosure)

## Purpose and scope

The assignment asks for a small but non-trivial domain delivered through a professional
toolchain rather than a single upload of finished code. The domain chosen is a personal
reading list, because it has enough structure to make a persistence layer, an index and a
queue worth building, and little enough that the toolchain stays the centre of the work.

What the application does:

- adds books by ISBN, checking the ISBN-10 and ISBN-13 check digits arithmetically;
- moves a book through `to-read`, `reading`, `finished` and `abandoned`, refusing transitions
  that make no sense (you cannot finish a book you never started);
- rates finished or in-progress books, and keeps timestamped notes;
- tags books and searches across titles, authors and tags;
- suggests search terms by prefix;
- produces a reading queue from the open books;
- reports totals, average rating, most-used tags and additions per month;
- imports and exports CSV so the shelf can be edited in a spreadsheet.

## Requirements

- A JDK 17 or newer (`java -version`).
- No other installation: the Gradle wrapper is committed and downloads Gradle 8.10.2 itself.
- The first build needs network access to Maven Central; afterwards the Gradle cache is enough.

## Build

```bash
./gradlew build
```

That runs compilation, the test suite, the coverage report, the coverage gate and detekt.
Individual pieces:

```bash
./gradlew test                        # tests only
./gradlew jacocoTestReport            # build/reports/jacoco/test/html/index.html
./gradlew jacocoTestCoverageVerification
./gradlew detekt                      # build/reports/detekt/detekt.html
./gradlew printToolVersions           # the pinned versions
./gradlew installDist                 # build/install/readinglist/bin/readinglist
```

`./gradlew build` from a clean clone is the acceptance test for the submission: it must
succeed with no manual steps beyond a JDK.

The same command runs on GitHub Actions for every push and every pull request
(`.github/workflows/build.yml`): JDK 17, a cached Gradle home, then `./gradlew build`, with the
test, coverage and analysis reports uploaded as artefacts. `main` is protected, so a pull
request cannot merge while the `build` check is red.

## Run

After `./gradlew installDist`:

```bash
build/install/readinglist/bin/readinglist --help
```

or, without installing:

```bash
./gradlew run --args="list"
```

On Windows the script is `build\install\readinglist\bin\readinglist.bat`.

Data lives in `~/.readinglist/library.json` unless `--data FILE` (or `READINGLIST_HOME`) says
otherwise, which is what makes the examples below safe to try:

```bash
readinglist --data /tmp/demo.json add \
  --title "Clean Code" --author "Robert C. Martin" \
  --isbn 978-0-13-235088-4 --tag craft --pages 464
readinglist --data /tmp/demo.json list
readinglist --data /tmp/demo.json start 1
readinglist --data /tmp/demo.json finish 1 --rating 5
readinglist --data /tmp/demo.json show 1
readinglist --data /tmp/demo.json search craft --suggest
readinglist --data /tmp/demo.json queue --by pages
readinglist --data /tmp/demo.json stats
```

Any command also accepts `--format json` for machine-readable output.

## Command reference

| Command | Purpose | Exit status |
| --- | --- | --- |
| `add --title --author --isbn [--tag] [--pages]` | add a book | 0, or 3 on a rejected value |
| `list [--status] [--tag] [--sort] [--limit]` | list books | 0 |
| `show <book>` | one book in full | 0, or 4 when not found |
| `start <book>` | move to `reading` | 0, or 3 on an illegal transition |
| `finish <book> [--rating 1..5]` | move to `finished` | 0, or 3 |
| `abandon <book>` | move to `abandoned` | 0, or 3 |
| `rate <book> --stars 1..5` | rate a started book | 0, or 3 |
| `note <book> --text` | append a note | 0, or 3 |
| `tag <book> [--add] [--remove]` | change tags | 0, or 3 |
| `search QUERY [--suggest] [--limit]` | full-text search | 0, or 3 on an empty query |
| `queue [--by] [--limit]` | the reading order of open books | 0 |
| `stats` | aggregate view | 0 |
| `recent [--limit]` | books touched in this session | 0 |
| `import FILE` / `export FILE` | CSV exchange | 0, 3 or 5 |
| `remove <book> --yes` | delete a book | 0, 2 without `--yes` |
| `help [command]`, `version` | documentation | 0 |

A `<book>` reference may be a full id, an unambiguous id prefix, an ISBN (either form) or the
row number printed by `list`.

Exit codes are part of the contract and are used by the tests:

| Code | Meaning |
| --- | --- |
| 0 | success |
| 2 | the command line was malformed |
| 3 | the request was well formed but a domain rule rejected it |
| 4 | the book does not exist |
| 5 | the data file could not be read or written |

## Architecture

```
cli          RawArguments, CommandParser, Command, Renderer, HelpText, Main/CliRunner
  |            parses tokens, dispatches, renders, maps exceptions to exit codes
  v
domain       Library (aggregate root), Book, BookId, Isbn, Rating, BookStatus, Note
  |            enforces every invariant; owns the index, trie and recent cache
  v
index        InvertedIndex, Trie, RecentCache, Tokenizer
  |            the "non-trivial data structures used for a real purpose"
  v
store        LibraryStore (port), JsonFileStore, LibraryCodec, JsonValue/JsonParser, CsvFormat
               moves bytes and maps to/from JSON; knows nothing about commands
```

The dependency direction is one-way: `cli -> domain -> index`, and `store` is used by `cli`
for persistence and by `domain` only through plain data. Neither the domain nor the store
imports the CLI, which is why the whole application can be exercised without a process.

`docs/architecture.md` explains the decisions, the data structures and the trade-offs in
more detail.

## Data file

The shelf is one JSON document with an explicit schema version:

```json
{
  "schemaVersion": 1,
  "generator": "reading-list",
  "books": [
    {
      "id": "a11b0d1a-8517-4770-adea-2fcf9e2762ed",
      "isbn": "9780132350884",
      "title": "Clean Code",
      "authors": ["Robert C. Martin"],
      "tags": ["craft", "software"],
      "status": "finished",
      "rating": 5,
      "pages": 464,
      "notes": [{"text": "names matter", "createdAt": "2026-10-02T10:00:00Z"}],
      "addedAt": "2026-09-28T09:00:00Z",
      "startedAt": "2026-10-01T08:00:00Z",
      "finishedAt": "2026-10-03T20:00:00Z"
    }
  ]
}
```

Writes are atomic: the document is written to a temporary file in the same directory and then
moved over the old one, so an interrupted save cannot truncate the shelf. A file written by a
newer schema is refused rather than silently downgraded.

## Tests and coverage

```
209 tests, 0 failures
line coverage     93.1%  (1290/1386)
branch coverage   79.2%  (707/893)
```

| Package | Line coverage |
| --- | --- |
| `domain` | 96.0% |
| `index` | 100.0% |
| `store` | 91.2% |
| `cli` | 91.0% |

The suite covers the domain rules (every legal and illegal status transition, validation
limits, ISBN checksums), the data structures in isolation, the JSON parser's failure modes,
CSV quoting and round trips, the argument parser's rules, and the CLI end to end through
`CliRunner` with a temporary data file. HTML report: `build/reports/jacoco/test/html/index.html`.

`jacocoTestCoverageVerification` fails the build below 80% line or 70% branch coverage, and
`check` depends on it, so coverage is a gate rather than a report nobody reads.

## Static analysis

Detekt 1.23.7 runs from the build with `maxIssues: 0` and `warningsAsErrors: true`:

```
$ ./gradlew detekt
BUILD SUCCESSFUL
```

At submission the analysis reports **zero findings**; there are no baselines and no
`@Suppress` annotations in the source. Where a threshold was deliberately relaxed (the CLI
dispatcher is a table of alternatives; the ISBN checksum is arithmetic over character
positions), the reason is recorded in `config/detekt/detekt.yml` next to the setting and in
`docs/static-analysis.md`.

## Branching model

Short-lived feature branches, one per package boundary, each opened as a pull request against
`main` and merged with `--no-ff` so the history keeps the branch shape. `main` is protected by
convention: nothing is pushed to it directly, and every merge is preceded by a green `check`.

The written model, the branch list and the review checklist are in
`docs/branching-model.md`; the four pull-request descriptions are preserved in
`docs/pull-requests/`.

## Project record

`docs/project-record.md` keeps the running record the brief asks for: decisions and their
reasons, the state of each part of the toolchain, and what was done each week. It was updated
as the work progressed, not after it.

## Reflection: what the toolchain changed

Three changes are worth naming.

**The build became a contract.** Once `./gradlew build` had to succeed from a clean clone, two
habits disappeared: relying on an IDE to compile, and adding a dependency without pinning it.
The wrapper and the version pins are the reason a second machine reproduces the first.

**Tests moved from validation to design.** Writing the CLI parser tests first forced the
`RawArguments`/`Command` split: a tokeniser that returns values and flags, and a command
parser that knows each command's accepted options. Had the parser been one function, the tests
would have had to reach into string matching, and the "unknown option" message would have been
an accident rather than a decision.

**Analysis changed what the code looks like.** Detekt's complexity and parameter rules pushed
`Library` towards small, named methods, and the `LoopWithTooManyJumpStatements` finding
produced `Trie.prunePath`, which is clearer than the loop it replaced. A rule that only ever
produces style noise would have been turned off; these produced structure.

What I would do differently: the recent-books cache is per session and therefore hard to
demonstrate; a persisted "last opened" timestamp on the book would have made the feature
visible in `list` and removed a special case.

## Academic integrity and disclosure

Libraries and documentation used are cited in `docs/report/report.md`; there are no runtime
dependencies beyond the Kotlin standard library.

The implementation was produced with AI assistance (DeepSeek Harness), used as a pair
programmer for code, tests and documentation; the design decisions, the review of every file
and the verification runs are the student's. This is disclosed here and in the report, as the
brief requires generated code to be disclosed rather than presented as unaided work.
