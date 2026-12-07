# Wikitext

The wikitext parser reads a page into a tree of templates, parameters, links, headings and tags,
lets a bot change parts of it, and writes the page back with every untouched part exactly as it
was. That is what keeps a bot's diff to the change it meant to make. Parsing touches no network.

## Parsing and editing

=== "Kotlin"

    ```kotlin
    val code = Wikitext.parse("{{col|en|vog|tephra}}")
    val edited = code.mapTemplates("col") { it.withParameter("4", "lahar") }
    println(edited.serialize())
    ```

=== "TypeScript"

    ```typescript
    import { parse } from "kwikibot";

    const code = parse("{{col|en|vog|tephra}}");
    const edited = code.mapTemplates("col", (template) => template.withParameter("4", "lahar"));
    console.log(edited.toString());
    ```

This prints `{{col|en|vog|tephra|lahar}}`. Nodes are immutable values: every edit returns a new
`Markup` (a `Wikitext` in TypeScript), and every node that was not touched keeps the exact text it
was parsed from. `serialize()` in Kotlin and `toString()` in TypeScript give the text to save.

A query reads the tree without changing it:

=== "Kotlin"

    ```kotlin
    val code = Wikitext.parse("==English==\n===Noun===\n{{en-noun}}\n\n{{col|en|vog|tephra}}\n")

    code.templates("col").single().value("2")
    code.wikilinks()
    val english = code.outline().find("English", level = 2)

    val edited = code
        .mapTemplates("col") { it.withParameter("4", "lahar") }
        .addCategory("Volcanoes")
    edited.serialize()
    ```

=== "TypeScript"

    ```typescript
    import { parse } from "kwikibot";

    const code = parse("==English==\n===Noun===\n{{en-noun}}\n\n{{col|en|vog|tephra}}\n");

    code.templates("col")[0].get("2");
    code.links();
    const english = code.outline().find("English", 2);

    const edited = code
      .mapTemplates("col", (template) => template.withParameter("4", "lahar"))
      .addCategory("Volcanoes");
    edited.toString();
    ```

## What the parser accepts

`Wikitext.parse` never fails: no input is rejected, and markup that does not parse, such as an
unclosed template or a stray bracket, stays literal text, which is what MediaWiki renders. Nor does
any input nest too deep: templates, links or tags nested a hundred thousand levels deep parse,
compare and write back like any other page, on every platform and whatever the thread's stack.

The parser finds templates, parameters and headings where MediaWiki does, and ends HTML tags where
MediaWiki's paragraphs and lists end them. It is checked against MediaWiki's own parse of 288
fragments, and against 230 real pages from six wikis that must write back byte for byte. Parsing
stays linear in the length of the page, also on the pathological shapes the tests throw at it.

## Parsing as a particular wiki

What a wiki is configured with changes how its wikitext reads, so a wiki can say:

=== "Kotlin"

    ```kotlin
    val options = wiki.parseOptions()
    val rules = wiki.titleRules()
    val code = Wikitext.parseExact(page.text, options)

    code.templates(listOf("l", "link"), rules)
    code.ranges()[code.templates().first()]
    ```

=== "TypeScript"

    ```typescript
    import { parseExact } from "kwikibot/wikitext";

    const options = await wiki.parseOptions();
    const rules = await wiki.titleRules();
    const code = parseExact(page.text, options);

    code.templatesNamed(["l", "link"], rules);
    code.ranges().ofNode(code.templates()[0].node);
    ```

`parseOptions()` holds the wiki's extension tags and URL schemes, and `titleRules()` its namespace
names, first-letter case and parser functions. `Wikitext.parse(text)` without options uses the
settings of Wikimedia's wikis.

With the rules, `templates` (`templatesNamed` in TypeScript) finds `{{l}}`, `{{Template:l}}` and
`{{subst:l}}` alike, and treats `{{L}}` as the same template only where the wiki does, which
Wiktionary does not. Without rules, names are compared ignoring the case of their first letter.
`Template.key` is the page a template transcludes, resolved as MediaWiki resolves it; in TypeScript
`keyIn(rules)` resolves it under a given wiki's rules.

`parseExact` throws if the tree would not write back as given, for a bot about to save an edit built
on it. `ranges()` says where each node, parameter and attribute sits in the text.

## Changing a page

Templates edit themselves: `mapTemplates`, `withParameter` and `withoutParameter`. Extension
functions in `com.fenakhay.kwikibot.wikitext.ops` add section outlines and section editing,
categories and language links, and `replaceText`; in TypeScript these are methods of `Wikitext`.

`replaceText` changes prose and leaves templates, link targets, comments, tag attributes and the
contents of tags such as `<pre>` alone, unless its `TextScope` says otherwise:

=== "Kotlin"

    ```kotlin
    val code = Wikitext.parse("The volcanos erupt. {{l|en|volcanos}} <pre>volcanos</pre>")

    val prose = code.replaceText(Regex("\\bvolcanos\\b"), "volcanoes")
    val everywhere = code.replaceText(Regex("\\bvolcanos\\b"), "volcanoes", TextScope.EVERYWHERE)
    ```

=== "TypeScript"

    ```typescript
    import { parse } from "kwikibot";

    const code = parse("The volcanos erupt. {{l|en|volcanos}} <pre>volcanos</pre>");

    const prose = code.replaceText(/\bvolcanos\b/, "volcanoes");
    const everywhere = code.replaceText(/\bvolcanos\b/, "volcanoes", "everywhere");
    ```

`Isbn` validates ISBNs (`parseIsbn` and `isValidIsbn` in TypeScript), `CosmeticChanges` applies named
passes with nothing on by default, and `wiki.signatures()` reads signature timestamps.

## What the parser does not do

The parser does not expand templates. It reads the page as written, so markup that a template
produces, such as a table row or a category, is not in the tree. `wiki.pages.expandText` and
`wiki.renderer` ask the wiki for the expanded or rendered result; in TypeScript they are
`wiki.pagesService.expandText` and `wiki.render`.

## Tables

`tables()` gives the `{| … |}` tables of a page, each with its rows, cells, header and columns. An
edit to a table returns the whole page with only that part rewritten.

=== "Kotlin"

    ```kotlin
    val page = Wikitext.parse(text)
    val table = page.tables().first()

    val heights = table.column("Height").map { it?.text }
    val etna = table.rows[1].cells[0]
    val renamed = etna.withContent("[[Mount Etna]]")
    val longer = renamed.tables().first().withRow("Fuji", "3,776 m")

    val written =
        TableBuilder()
            .sortable()
            .caption("Volcanoes")
            .header("Name", "Height")
            .row("Etna", "3,357 m")
            .build()
    ```

=== "TypeScript"

    ```typescript
    import { parse } from "kwikibot";

    const page = parse(text);
    const table = page.tables()[0];

    const heights = table.column("Height").map((cell) => cell?.text);
    const etna = table.rows[1].cells[0];
    const renamed = etna.withContent("[[Mount Etna]]");
    const longer = renamed.tables()[0].withRow(["Fuji", "3,776 m"]);

    const written = kwikibot
      .createTableBuilder()
      .sortable()
      .caption("Volcanoes")
      .header(["Name", "Height"])
      .row(["Etna", "3,357 m"])
      .build();
    ```

### Reading tables

`tables()` reads tables as MediaWiki's own table pass does: markup at the start of a line, `||` and
`!!` for further cells, attributes before a cell's first `|`, `{{!}}` as a pipe, cells over several
lines, rows with no `|-`, and tables left open or never opened. A table nested in a cell is reached
from that cell's `tables()`.

Each `Cell` (`TableCell` in TypeScript) has its `content` as `Markup` and its `text`, and a table its
`grid` with `rowspan` and `colspan` laid out, its `headers` and `column(name)`. The view is worked out
over the parsed nodes when asked for, so parsing costs the same as before. It is checked against
MediaWiki's rendering of the corpus's tables, the limits below aside, and against every table on its
real pages.

### Editing tables

Every edit, `withContent`, `withAttributes`, `withRow`, `withRowAt`, `withoutRow` and `withColumn`,
returns the whole page with only that part of the table rewritten, every other node the instance it
was, and new rows in the table's own style. Text that would read as table markup, such as `a || b`,
is escaped. What cannot be escaped, and markup that would change the table some other way, is
refused with an `IllegalArgumentException`.

`TableBuilder` writes new tables with the same escaping; in TypeScript `createTableBuilder()` makes
one.

### Limits

A table, row or cell that a template writes, such as `{{table start}}`, is not in the page as
written, and so not among its tables. HTML `<table>` markup is read as tags, and so is not a table
here. A `||` inside bold text or a link is read as part of it, where MediaWiki would split the cell
there.
