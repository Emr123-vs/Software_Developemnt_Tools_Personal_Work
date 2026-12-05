# Static analysis

## Tool and configuration

| Item | Value |
| --- | --- |
| Tool | Detekt 1.23.7 (`io.gitlab.arturbosch.detekt`) |
| Run by | `./gradlew detekt`, and by `./gradlew check` |
| Configuration | `config/detekt/detekt.yml`, `buildUponDefaultConfig = true` |
| Baseline | none |
| Severity policy | `maxIssues: 0`, `warningsAsErrors: true` |
| Reports | `build/reports/detekt/detekt.{html,xml,txt}` |
| Formatting | detekt-formatting (ktlint rules) enabled |

The build uses detekt's defaults as the starting point and overrides only what this project has
a reason to disagree with. A baseline would hide findings rather than resolve them, so there is
none; `@Suppress` is not used anywhere in `src/`.

## Result at submission

```
$ ./gradlew detekt
BUILD SUCCESSFUL
```

Zero findings across the main and test source sets at `v1.0.0`.

## Deviations, and why

Every entry below is a deliberate decision, recorded next to the setting in
`config/detekt/detekt.yml`.

### Complexity thresholds

| Rule | Default | Ours | Reason |
| --- | --- | --- | --- |
| `LongMethod` | 60 | 110 | The CLI dispatcher (`CliRunner.execute`) and the CSV row parser are tables of alternatives. Splitting them scatters one decision across several methods and makes the "which command writes what" question harder to answer. |
| `CyclomaticComplexMethod` | 15 | 30 | Same reason: a `when` over seventeen commands has seventeen branches by construction. |
| `LongParameterList` (functions/constructors) | 6 | 8 | `Library.importBook` takes the seven independent values of a book. A "draft" wrapper would add a type without adding a constraint. |
| `TooManyFunctions` (class) | 11 | 40 | `Library` is the aggregate root and the only place the invariants live; splitting it into "queries" and "commands" would put half the invariants in each. |

### `MagicNumber`

The ISBN checksum and the JSON parser are arithmetic over character positions. The modulus
(11), the hexadecimal radix (16) and the offsets into an ISBN string (3, 4, 6, 9, 12) are
structural properties of the formats, not tunable parameters; naming them would obscure the
algorithm. They are listed in `ignoreNumbers` with that note in the config file. Genuine
constants — `ISBN_13_WEIGHT`, `MAX_PAGES`, `MAX_NOTE_LENGTH`, `TOP_TAGS`, the ambiguous-reference
preview width — are named in the code.

### `SwallowedException`

`AtomicMoveNotSupportedException` is ignored on purpose: the store falls back to a plain
`Files.move(..., REPLACE_EXISTING)` because the platform cannot do better, and there is no
cause to propagate. It is listed in `ignoredExceptionTypes`. Every other catch either wraps the
cause (`AppException.Storage(detail, cause)`) or rethrows with the cause attached
(`AppException.Invalid(detail, cause)` when an import row fails).

### Formatting

ktlint rules are enabled (indentation, argument wrapping, trailing commas, import ordering, no
wildcard imports, final newline) and were applied with `autoCorrect` once during development.
`autoCorrect` is **off** in the committed build: a check that rewrites source is not a check.

## What the analysis changed

Three findings changed the code rather than the configuration:

1. `ReturnCount` on `InvertedIndex.search` produced a single-result loop that returns early,
   which is both shorter and easier to reason about than the nested `forEach` it replaced.
2. `LoopWithTooManyJumpStatements` on `Trie.remove` produced `prunePath`, a named operation
   with one exit condition; the original loop had both `break` and `continue`.
3. `ComplexCondition` on the CSV `escape` and the JSON number parser produced `needsQuoting`
   and `atFractionOrExponent`, which name the condition instead of explaining it in a comment.
