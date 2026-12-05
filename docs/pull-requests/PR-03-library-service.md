# PR #3 — the Library aggregate

**Branch:** `feature/library-service` → `main`
**Scope:** `domain/Library.kt`, `src/test/.../domain/LibraryTest.kt`

## Why

The rules of the shelf need one owner. Scattering them across the CLI's `start`, `finish` and
`import` handlers would allow three behaviours to drift apart, and none of them could be tested
without a process.

## What changed

- `Library`: an in-memory aggregate holding the books and owning the index, trie and recent
  cache. Every mutation keeps all four consistent.
- Lifecycle: `start`, `finish` (optional rating), `abandon`, `rate`, `addNote`, `addTags`,
  `removeTags`, `remove` — each with the transitions it rejects and a message that names the
  book and the reason.
- Validation: title, authors (de-duplicated case-insensitively), tags (lower-cased, alphabet
  constrained), page count, note length and note count.
- Queries: `list`, `search`, `suggest`, `queue` (priority/rating/pages/added), `stats`,
  `recentBooks`.
- `resolve` accepts an id, an unambiguous id prefix, an ISBN in either form, or the one-based
  row number from `list`.
- 34 tests using a frozen `Clock` and deterministic ids.

## Decisions

- `Clock` and the id generator are constructor parameters. Deterministic ids make assertions
  readable (`book-1`), and a frozen clock makes timestamp assertions exact rather than "recent".
- `stats` returns a value object rather than printing: rendering belongs to the CLI, and the
  numbers should be assertable without parsing text.
- `add` and `importBook` share a private `create`, so a CSV cannot smuggle in a book the CLI
  would reject.

## Problems found and fixed

- `Show` by ISBN-10 did not resolve a book stored under ISBN-13. Fixed by normalising both
  sides through `Isbn.asIsbn13()` in `findByIsbn` and using the same normalisation for duplicate
  detection.
- The queue initially included finished books. Fixed by filtering to open books before building
  the `PriorityQueue`.

## Testing

`./gradlew test --tests "nuist.setu.readinglist.domain.LibraryTest"` — 34 tests, green.

## Review checklist

- [x] `./gradlew check` passes on the branch
- [x] Every legal transition and every rejected transition has a test
- [x] Dependency direction unchanged
- [x] No configuration added
- [x] Documented in `docs/architecture.md`
