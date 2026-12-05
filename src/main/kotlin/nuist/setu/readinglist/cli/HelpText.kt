package nuist.setu.readinglist.cli

/**
 * The text of `help` and the per-command notes.
 *
 * The texts live in a table rather than a `when`, so adding a command means adding one entry
 * and the dispatcher that reads it stays trivial. Keeping it out of the renderer also makes
 * the text testable on its own.
 */
object HelpText {

    private const val NO_HELP = "no help for that command; run 'readinglist help' for the list of commands"

    private val OVERVIEW = """
        readinglist ${Renderer.VERSION} - a command-line reading list

        Usage:
          readinglist [--data FILE] [--format table|json] <command> [arguments]

        Commands:
          add       add a book to the shelf
          list      list books, optionally filtered and sorted
          show      show everything recorded about one book
          start     move a book to 'reading'
          finish    mark a book finished, optionally with a rating
          abandon   give up on a book
          rate      rate a book you have started
          note      attach a note to a book
          tag       add or remove tags
          search    full-text search, with optional prefix suggestions
          queue     the order in which to read what is open
          stats     totals, ratings, tags and additions per month
          recent    books you looked at recently
          import    load books from a CSV file
          export    write the shelf to a CSV file
          remove    delete a book from the shelf
          help      this text, or `help <command>`
          version   the version of the tool

        Examples:
          readinglist add --title "Clean Code" --author "Robert C. Martin" --isbn 9780132350884 --tag craft --pages 464
          readinglist list --status reading --sort rating
          readinglist search "clean" --suggest
          readinglist finish 1 --rating 5
          readinglist export ~/shelf.csv

        Every command accepts --data FILE to work on a different library and --format json
        for machine-readable output. See 'help <command>' for the options of one command.
    """.trimIndent()

    private val COMMANDS: Map<String, String> = mapOf(
        "add" to """
            add - add a book

            Usage: readinglist add --title TITLE --author AUTHOR --isbn ISBN [options]

              --title   the title, required
              --author  an author, required; repeat the option for several authors
              --isbn    an ISBN-10 or ISBN-13, required; hyphens are accepted
              --tag     a tag, repeatable
              --pages   the number of pages

            The ISBN is checked arithmetically, and a book already on the shelf with the
            same ISBN is rejected rather than duplicated.
        """.trimIndent(),
        "list" to """
            list - list books

            Usage: readinglist list [options]

              --status  to-read | reading | finished | abandoned
              --tag     only books carrying this tag
              --sort    added (default) | title | rating | pages
              --limit   show at most this many books
        """.trimIndent(),
        "show" to """
            show - show one book

            Usage: readinglist show <book>

            <book> is an id, an id prefix, an ISBN or the position shown by `list`.
        """.trimIndent(),
        "start" to """
            start - start reading

            Usage: readinglist start <book>

            Allowed from 'to-read' or 'abandoned'. A book that is already being read or
            already finished is rejected.
        """.trimIndent(),
        "finish" to """
            finish - finish a book

            Usage: readinglist finish <book> [--rating 1..5]

            Allowed from 'reading'; the book must have been started first.
        """.trimIndent(),
        "abandon" to """
            abandon - give up on a book

            Usage: readinglist abandon <book>

            Allowed from 'to-read' or 'reading'.
        """.trimIndent(),
        "rate" to """
            rate - rate a book

            Usage: readinglist rate <book> --stars 1..5

            A book that has not been started cannot be rated.
        """.trimIndent(),
        "note" to """
            note - attach a note

            Usage: readinglist note <book> --text "the text of the note"

            Notes are append-only and carry the time they were written.
        """.trimIndent(),
        "tag" to """
            tag - change tags

            Usage: readinglist tag <book> [--add TAG]... [--remove TAG]...

            A tag that is removed must currently be present.
        """.trimIndent(),
        "search" to """
            search - search the shelf

            Usage: readinglist search QUERY [--suggest] [--limit N]

            Terms are matched against titles, authors and tags; several terms must all
            match. --suggest lists the vocabulary that starts with the query instead.
        """.trimIndent(),
        "queue" to """
            queue - what to read next

            Usage: readinglist queue [--by priority|rating|pages|added] [--limit N]

            Only open books (to-read and reading) take part.
        """.trimIndent(),
        "stats" to """
            stats - the state of the shelf

            Usage: readinglist stats

            Reports totals per status, the average rating, the most used tags and the
            number of books added in each month.
        """.trimIndent(),
        "recent" to """
            recent - recently opened books

            Usage: readinglist recent [--limit N]

            The most recently shown or changed books, newest first. The list is kept in
            memory for the session and is not part of the data file.
        """.trimIndent(),
        "import" to """
            import - load a CSV file

            Usage: readinglist import FILE

            The file must have the header isbn,title,authors,tags,status,rating,pages.
            Authors are separated by ';', tags by spaces. Rows already on the shelf by ISBN
            are skipped and reported.
        """.trimIndent(),
        "export" to """
            export - write a CSV file

            Usage: readinglist export FILE

            Writes the same format that `import` reads.
        """.trimIndent(),
        "remove" to """
            remove - delete a book

            Usage: readinglist remove <book> --yes

            Deleting is destructive and is refused unless --yes is given.
        """.trimIndent(),
        "help" to """
            help - this text

            Usage: readinglist help [command]
        """.trimIndent(),
        "version" to """
            version - print the version

            Usage: readinglist version
        """.trimIndent(),
    )

    fun overview(): String = OVERVIEW

    fun forCommand(name: String): String = COMMANDS[name.trim().lowercase()] ?: NO_HELP
}
