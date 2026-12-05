# PR #1 — domain values and ISBN validation

**Branch:** `feature/domain-model` → `main`
**Scope:** `domain/Errors.kt`, `domain/Isbn.kt`, `domain/Book.kt`, `src/test/.../domain/{IsbnTest,BookTest}.kt`

## Why

Everything else depends on a book that cannot exist in an invalid state. This PR establishes
the value objects and the failure taxonomy before any behaviour is built on top of them.

## What changed

- `AppException` sealed class with `Usage`, `Invalid`, `NotFound`, `Storage`, each carrying an
  `ExitCode` (2/3/4/5).
- `Isbn`: hyphen/space normalisation, ISBN-10 checksum (modulus 11, `X` accepted), ISBN-13
  checksum with the 978/979 prefix rule, `formatted()` for display, and `asIsbn13()` for
  comparison across the two forms.
- `Book`, `BookId`, `Rating` (1..5, validated), `BookStatus` (four states, parsed from tokens),
  `Note`.
- 20 tests, including every rejected ISBN case: wrong check digit, wrong length, letters in the
  body, `Y` as a check character, and a checksum-valid ISSN that must be refused because its
  prefix is 977.

## Decisions

- Validation throws `AppException.Invalid`, not `IllegalArgumentException`: the CLI needs a
  message for a person and an exit code, and the domain should not have to know about exit
  codes… which it does only through the exception's own code, one small shared type.
- `Rating` and `BookId` are value classes: they erase to primitives at runtime and cannot be
  confused with a raw `Int` or `String` at compile time.
- `Book` is immutable. Nothing else can be responsible for keeping the index consistent if a
  caller can mutate a book behind the aggregate's back.

## Testing

`./gradlew test --tests "nuist.setu.readinglist.domain.*"` — 20 tests, green.

## Review checklist

- [x] `./gradlew check` passes on the branch
- [x] New rules are covered by tests that fail if the rule is removed
- [x] Dependency direction unchanged (`domain` imports nothing from `cli`/`store`)
- [x] No configuration added that is not explained
- [x] Documented in `docs/architecture.md`
