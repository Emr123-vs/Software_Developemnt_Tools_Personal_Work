# PR #2 — search index, prefix trie and recent cache

**Branch:** `feature/search-index` → `main`
**Scope:** `index/{Tokenizer,InvertedIndex,Trie,RecentCache}.kt`, tests for each.

## Why

The shelf needs three questions answered faster than a linear scan: which books contain a
term, which terms begin with a fragment, and what was looked at recently. Each maps to a
structure with its own invariant, so each gets its own type and its own tests.

## What changed

- `Tokenizer`: Unicode-aware token extraction, lower-casing, tokens shorter than two characters
  dropped (single letters are noise in an index, not signal).
- `InvertedIndex`: token → book ids, plus a reverse map so a book can be removed without
  scanning the vocabulary. `search` intersects the posting lists of all terms.
- `Trie`: insert, remove with path pruning, `contains`, lexicographic `completions(prefix, limit)`.
- `RecentCache`: access-ordered `LinkedHashMap` with `removeEldestEntry`, bounded at ten.
- 31 tests.

## Decisions

- The reverse map is not an optimisation detail; without it, `unindex` is O(vocabulary) and the
  index would drift when books are edited.
- Multi-term search is an intersection, not a union: a reader typing two words means both.
- The trie stores tokens, not books: it answers vocabulary questions, and keeping book ids out
  of it avoids a second consistency rule.

## Problems found and fixed

- First version kept stale postings after an edit. Fixed by re-indexing on every `put` and
  tracking the per-book token set, which the trie also uses to drop tokens that no longer exist.
- `Trie.remove` initially used a loop with both `break` and `continue`; detekt's
  `LoopWithTooManyJumpStatements` produced `prunePath`, which is easier to read.

## Testing

`./gradlew test --tests "nuist.setu.readinglist.index.*"` — 31 tests, green; 100% line coverage
of the package.

## Review checklist

- [x] `./gradlew check` passes on the branch
- [x] Each structure has tests for the empty, the single-element and the removal case
- [x] Dependency direction unchanged (`index` imports only `domain.BookId`)
- [x] Configuration unchanged
- [x] Documented in `docs/architecture.md`
