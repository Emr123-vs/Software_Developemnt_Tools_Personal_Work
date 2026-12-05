# PR #4 — JSON persistence and CSV exchange

**Branch:** `feature/persistence-store` → `main`
**Scope:** `store/{Json,LibraryCodec,LibraryStore,CsvFormat}.kt`, tests for each.

## Why

The shelf has to survive between invocations without dragging in an ORM or a serialisation
plugin. The file is also the user's backup, so it must be readable, versioned and safe to fail
on.

## What changed

- `JsonValue` plus a recursive-descent `JsonParser` and a pretty-printer. Strict: trailing
  commas, unquoted keys and fractional numbers are errors.
- `LibraryCodec`: `Book` ↔ JSON, with `schemaVersion` and `generator`; unknown fields ignored
  (hand-editing is allowed), missing or invalid fields reported with the book number.
- `LibraryStore` port and `JsonFileStore`: atomic write via a sibling temporary file and
  `ATOMIC_MOVE` with a `REPLACE_EXISTING` fallback.
- `CsvFormat`: RFC 4180 reader/writer — quoted separators, embedded newlines, doubled quotes,
  header-order independence.
- 55 tests.

## Decisions

- No `kotlinx.serialization`: a compiler plugin and a runtime dependency to encode a dozen
  fields is a poor trade, and the hand-written parser can be tested for the failure modes that
  matter.
- A newer schema is refused with both version numbers rather than partially read.
- A domain failure inside the file (`Book #3 is invalid: …`) is reported as `Storage`, because
  the file — not the command — is wrong.
- CSV authors are separated by `;` and tags by spaces, so a comma remains a pure field
  separator and the file opens cleanly in a spreadsheet.

## Problems found and fixed

- `Files.createTempFile(parent, …)` requires a non-null directory; the absolute parent of the
  data file is now resolved once and defaulted to `.`.
- A mis-typed ISBN inside the file surfaced as a validation error with no book number. Fixed by
  catching both `AppException` and `IllegalArgumentException` in `decodeBook` and re-throwing
  with the position.

## Testing

`./gradlew test --tests "nuist.setu.readinglist.store.*"` — 55 tests, green.

## Review checklist

- [x] `./gradlew check` passes on the branch
- [x] Round trip, corrupt input and atomic-write behaviour are all covered
- [x] Dependency direction unchanged (`store` imports `domain`, never `cli`)
- [x] No configuration added
- [x] Documented in `README.md` (data file) and `docs/architecture.md`
