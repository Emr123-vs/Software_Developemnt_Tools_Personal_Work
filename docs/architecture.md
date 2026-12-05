# Architecture note

This note is the "architecture note" the brief asks for: what the parts are, why the
boundaries sit where they do, and which alternatives were rejected.

## Context

`reading-list` is a single-user command-line application. It reads a command line, loads one
JSON document, changes it in memory, and writes it back. There is no server, no concurrency
and no long-running process. That simplicity is a constraint worth respecting: the
architecture should make the domain rules obvious, not anticipate a distributed future.

## Layers

```
+-------------------------------------------------------------+
| cli                                                         |
|  RawArguments  -> tokens, options, flags                    |
|  CommandParser -> Command + Invocation, per-command rules   |
|  Renderer      -> table / JSON output                       |
|  CliRunner     -> load, dispatch, save, exit code           |
+---------------------------+---------------------------------+
                            | calls
+---------------------------v---------------------------------+
| domain                                                      |
|  Library  (aggregate root, invariants, queries)             |
|  Book, BookId, Isbn, Rating, BookStatus, Note, AppException |
+---------------------------+---------------------------------+
                            | owns
+---------------------------v---------------------------------+
| index                                                       |
|  Tokenizer, InvertedIndex, Trie, RecentCache                |
+-------------------------------------------------------------+

+-------------------------------------------------------------+
| store         (used by cli; returns domain objects)         |
|  LibraryStore (port) -> JsonFileStore (atomic file write)   |
|  LibraryCodec (Book <-> JsonValue), JsonValue/JsonParser     |
|  CsvFormat (RFC 4180 reader/writer)                          |
+-------------------------------------------------------------+
```

The arrows are one-way. `domain` does not import `cli`, so no domain logic can be written in
terms of output formatting. `store` does not import `cli` either, so the file format cannot
grow command-specific shapes. `cli` imports both, because it is the composition root.

## Responsibilities

**`cli`** owns everything the user can see and nothing the user cannot. `RawArguments` is a
pure tokeniser: `--name value`, `--name=value`, repeated options, `--` terminator, short
aliases, and a small list of value-less flags (`--suggest`, `--yes`, `--help`, `--version`).
`CommandParser` then validates the tokens against the option set of the specific command, so a
typo such as `list --titel` is rejected instead of silently ignored. `Renderer` is the only
place that formats a book, which is why the table and the JSON output cannot drift.

**`domain`** owns the rules. `Library` is the aggregate root: it holds the books, and the
index, trie and recent cache are kept consistent by it on every mutation. Transitions
(`start`, `finish`, `abandon`, `rate`, `note`, `tag`, `remove`) are methods that either produce
a new immutable `Book` or throw `AppException.Invalid` with a message that names the book and
the reason. Input validation (title length, author list, tag alphabet, page count, note
length) lives here too, so importing a CSV cannot create a book the CLI would refuse.

**`index`** holds the data structures. They are separate from `Library` because they are
generic mechanisms with their own invariants and their own tests; `Library` decides when they
are updated.

**`store`** owns the bytes. `LibraryStore` is a two-method port (`load`, `save`); the JSON
implementation writes to a sibling temporary file and moves it into place, falling back to a
plain replace on filesystems without atomic moves.

## The data structures, and why they are there

The brief asks for at least two non-trivial data structures used for a real purpose. Three are
used, each answering a question the naive alternative answers badly.

### Inverted index (`index/InvertedIndex.kt`)

`Map<String, MutableSet<BookId>>` from token to the books containing it, plus the reverse map
`Map<BookId, Set<String>>` so a book can be un-indexed without scanning every posting list.

Without it, `search` re-tokenises every book on every query: O(books x text length) per search.
With it, indexing costs O(text) once per write and a query costs O(sum of posting-list sizes).
The reverse map is what makes `remove` O(tokens in that book) instead of O(whole vocabulary).

Multi-word queries intersect the posting lists, so "clean craft" means *both*, not either.
That is the behaviour a reader expects from a search box.

### Prefix trie (`index/Trie.kt`)

A character trie over the vocabulary, used by `search --suggest`. The inverted index can
answer "which books contain this token" but not "which tokens begin with `cle`"; answering the
second with a scan is O(vocabulary) per keystroke. The trie walks the prefix once and then
collects the subtree in lexicographic order, capped at a limit.

`remove` prunes nodes that no longer lead to a word, which keeps the trie from growing
monotonically as books are edited.

### Reading queue (`Library.queue`)

A `java.util.PriorityQueue` with a comparator per ordering (`priority`, `rating`, `pages`,
`added`). The `priority` ordering is a composite: open status first, then rating, then shorter
books, then title as a stable tie-break. Building the queue is O(n log n) for `n` open books;
the alternative — sorting the whole shelf on every call — would include finished books in the
ordering decision.

### Recent books (`index/RecentCache.kt`)

An access-ordered `LinkedHashMap` with `removeEldestEntry` overridden: O(1) touch, O(1)
eviction, bounded at ten entries. A list would need a linear scan and manual de-duplication on
every touch.

### Statistics (`Library.stats`)

A `TreeMap<YearMonth, Int>` for additions per month, because the report must be chronological
without a second sort, and a `TreeMap<String, Int>` for tag counts, which gives the
alphabetical tie-break for free.

## Persistence

The data file is a single JSON document with `schemaVersion`, `generator` and `books`. Four
decisions:

1. **A hand-written JSON codec.** The file format is a dozen fields; `kotlinx.serialization`
   would add a compiler plugin and a runtime dependency to express it. The codec is ~200 lines
   with its own tests, and the parser is strict: trailing commas, unquoted keys and fractional
   numbers are errors, not things to repair. Repairing a corrupt file is how data disappears.
2. **Schema version.** A file written by a newer version is refused with a message naming both
   versions, rather than being read with unknown fields dropped.
3. **Atomic replace.** `Files.createTempFile` in the target directory, write, then
   `Files.move(..., ATOMIC_MOVE)`; a crash leaves the previous file intact.
4. **Domain errors, not storage errors, for content.** A book with an invalid ISBN inside an
   otherwise valid document is reported as a storage error that quotes the book number, because
   the file — not the user's command — is what is wrong.

## Error model and exit codes

`AppException` is a sealed class with four cases, each carrying an `ExitCode`:

| Case | Code | Example |
| --- | --- | --- |
| `Usage` | 2 | unknown command, unknown option, missing `--title` |
| `Invalid` | 3 | ISBN checksum failure, illegal status transition |
| `NotFound` | 4 | `show does-not-exist` |
| `Storage` | 5 | unreadable or corrupt data file |

Anything that is not an `AppException` is a defect and is allowed to escape as a stack trace,
rather than being reported as "something went wrong" with exit code 1. The distinction matters
during development: a user error is a test failure waiting to be written, a defect is a bug.

## CLI contract

- Global options may appear before or after the command: `--data FILE`, `--format table|json`.
- Each command declares its accepted options; anything else is a usage error.
- `--limit` is positive and capped at 500, so a typo cannot print a million rows.
- `--yes` is required for `remove`; deleting is the one irreversible operation.
- Output is ASCII-only, so it survives a Windows console with a legacy code page during the
  demonstration.

## Alternatives considered

- **A single `Main.kt` with `when (args[0])`.** Rejected: the parser tests would become string
  matching, and per-command validation would be implicit.
- **SQLite via JDBC.** Rejected: it would hide the persistence layer behind a driver while
  adding a dependency; a document store is proportionate to a single-user list.
- **An interface per use case (command objects).** Rejected as ceremony at this size; the
  `Command` sealed interface plus a dispatcher gives the same testability without a class per
  verb.
- **Storing the index on disk.** Rejected: the shelf is small, and rebuilding at load keeps the
  file human-editable and the correctness argument simple.

## Known limitations

- The recent-books cache is per session, not persisted (documented as a deliberate trade-off in
  the report).
- `import` is all-or-nothing per file: a bad row aborts the import before anything is saved.
- There is no concurrency control; two simultaneous `readinglist` processes can lose one
  update. For a single-user CLI this is acceptable and is stated rather than hidden.
