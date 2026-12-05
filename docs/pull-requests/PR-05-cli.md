# PR #5 — command-line interface and process shell

**Branch:** `feature/cli` → `main`
**Scope:** `cli/{RawArguments,Command,CommandParser,Renderer,HelpText,Main}.kt`, tests for each.

## Why

The application is only usable from a terminal, so the command line is a first-class interface
with its own rules: which options a command accepts, what a bad reference means, what exit code
a script can rely on.

## What changed

- `RawArguments`: tokeniser for `--name value`, `--name=value`, repeated options, `--`
  terminator, short aliases (`-h`, `-v`), and a declared set of value-less flags
  (`--suggest`, `--yes`, `--help`, `--version`).
- `Command` sealed interface: seventeen commands as data classes.
- `CommandParser`: per-command option sets, required options, positional arity, `--limit`
  bounds, rating parsing, and conflict rules (`--add` and `--remove` of the same tag).
- `Renderer`: table and JSON output for books, one book, stats and suggestions; ASCII-only.
- `HelpText`: overview plus one page per command, held in a table rather than a `when`.
- `CliRunner`: loads, dispatches, saves, renders, and maps `AppException` to exit codes.
  Constructed with streams, a clock and a store factory so the whole CLI is testable in-process.
- 69 tests, including 23 end-to-end cases through `CliRunner`.

## Decisions

- Two-stage parsing separates "what did the user type" from "what does this command accept".
  `--titel` is a usage error naming the option and the command, not a silently ignored token.
- Exit codes are a contract: 2 usage, 3 validation, 4 not found, 5 storage. Tests assert on
  them, so a change is a deliberate change.
- `remove` requires `--yes`; every other command is reversible by re-typing it.
- Output is ASCII-only because the demonstration runs on a Windows console with a legacy code
  page; a beautiful box-drawing table that renders as mojibake is worse than a plain one.

## Problems found and fixed

- `--suggest query` was read as an option with the value `query`. Fixed by declaring
  value-less flags in the tokeniser and covering the ambiguous form with a test.
- `--help add` was read as an option with value `add`, so help fell through to "no command".
  Same fix.
- The table renderer truncated a rating column with a Unicode ellipsis; replaced with ASCII,
  and rating is rendered as `4/5` rather than stars for the same console reason.

## Testing

`./gradlew test --tests "nuist.setu.readinglist.cli.*"` — 69 tests, green.

Manual check:

```
build/install/readinglist/bin/readinglist --data demo.json add --title "Clean Code" \
  --author "Robert C. Martin" --isbn 978-0-13-235088-4 --tag craft --pages 464
build/install/readinglist/bin/readinglist --data demo.json list
```

## Review checklist

- [x] `./gradlew check` passes on the branch
- [x] Every command has at least one success test and one failure test
- [x] Dependency direction unchanged (`cli` is the only layer that imports `store`)
- [x] No configuration added that is not explained
- [x] `help` covers every command
