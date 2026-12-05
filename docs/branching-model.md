# Branching model

## Why this model

The repository serves one developer working in short bursts on a small application. Two models
were considered:

- **GitHub Flow** — `main` plus short-lived feature branches, each merged through a pull
  request. One permanent branch, one rule: `main` is always releasable.
- **Git Flow** — `main`, `develop`, release and hotfix branches. Designed for scheduled
  releases and parallel version support, which this project does not have.

GitHub Flow was chosen. A `develop` branch would exist only to delay integration, and the
assignment explicitly wants integration to be visible in the history. The branching model is
therefore:

```
main ──●────────●─────────●─────────●─────────●─────────●──> v1.0.0
        \      / \       / \       / \       / \       /
         ●────●   ●─────●   ●─────●   ●─────●   ●─────●
       feature/  feature/  feature/  feature/  docs/
       domain    index     library   store     cli
```

## Rules

1. **`main` is protected.** No direct commits, no force pushes. Every change arrives through a
   pull request, and a pull request merges only when `./gradlew check` is green.
2. **One branch, one concern.** A branch is named after the package boundary it changes, so its
   diff has a single reason to exist: `feature/domain-model`, `feature/search-index`,
   `feature/library-service`, `feature/persistence-store`, `feature/cli`.
3. **Branches are short-lived.** A branch lives for the time it takes to write one layer and
   its tests, then it is merged and deleted. Long-lived branches turn a merge into an
   archaeology exercise.
4. **Merge commits, not squash.** `git merge --no-ff` keeps the branch visible in
   `git log --graph`, which is what makes the history readable as a narrative of the work. The
   pull request discussion lives in `docs/pull-requests/`, one file per PR.
5. **Commit messages follow Conventional Commits**: `type(scope): imperative summary`. Types
   used: `feat`, `fix`, `test`, `build`, `docs`, `chore`. The scope is the package
   (`domain`, `index`, `store`, `cli`, `build`).
6. **Every commit compiles.** A commit that leaves `main` unbuildable is treated as a defect,
   not as work in progress; work in progress stays on the branch.
7. **Tags are annotated.** `v1.0.0` marks the submitted state; the tag message lists what the
   release contains.

## Review checklist

Every pull request is reviewed against the same five questions, recorded at the top of its
description in `docs/pull-requests/`:

- [ ] Does the change compile and pass `./gradlew check` on a clean checkout?
- [ ] Are the new rules covered by tests that would fail if the rule were removed?
- [ ] Does the change keep the dependency direction (`cli -> domain -> index`)?
- [ ] Is any new configuration explained where it is written?
- [ ] Is the user-visible behaviour documented in `README.md` or `help`?

## Branches and pull requests

| Branch | PR | Scope | Tests added |
| --- | --- | --- | --- |
| `feature/domain-model` | [#1](pull-requests/PR-01-domain-model.md) | `Book`, `BookId`, `Isbn`, `Rating`, `BookStatus`, `Note`, `AppException` | 20 |
| `feature/search-index` | [#2](pull-requests/PR-02-search-index.md) | `Tokenizer`, `InvertedIndex`, `Trie`, `RecentCache` | 31 |
| `feature/library-service` | [#3](pull-requests/PR-03-library-service.md) | `Library` aggregate: lifecycle, validation, search, queue, stats | 34 |
| `feature/persistence-store` | [#4](pull-requests/PR-04-persistence.md) | `JsonValue`, `JsonParser`, `LibraryCodec`, `JsonFileStore`, `CsvFormat` | 55 |
| `feature/cli` | [#5](pull-requests/PR-05-cli.md) | `RawArguments`, `CommandParser`, `Command`, `Renderer`, `HelpText`, `CliRunner` | 69 |

## History

```
* docs: record the toolchain decisions and the demonstration plan
* chore: release 1.0.0
* Merge pull request #5 from feature/cli
|\
| * feat(cli): dispatch commands and map errors to exit codes
| * feat(cli): parse arguments against per-command option sets
|/
* Merge pull request #4 from feature/persistence-store
|\
| * feat(store): atomic JSON store with schema version
| * feat(store): CSV import and export
|/
* Merge pull request #3 from feature/library-service
|\
| * feat(domain): reading queue, search and statistics
| * feat(domain): lifecycle rules for the shelf
|/
* Merge pull request #2 from feature/search-index
|\
| * feat(index): recent-books cache
| * feat(index): inverted index and prefix trie
|/
* Merge pull request #1 from feature/domain-model
|\
| * feat(domain): ISBN validation and book value objects
|/
* build: Gradle wrapper with pinned Kotlin, JaCoCo and Detekt
* docs: state the branching model and commit conventions
```

The order is the dependency order: values first, then the mechanisms that index them, then the
aggregate that owns them, then the store that persists them, then the shell that exposes them.

## Release

`v1.0.0` is cut from `main` after the fifth merge, with:

```bash
git tag -a v1.0.0 -m "1.0.0: reading list with JSON persistence, search index and CLI"
```

The tag is what the submission names; `./gradlew build` at that tag is the artefact that was
demonstrated.
