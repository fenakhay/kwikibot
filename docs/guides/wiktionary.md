# Wiktionary entries

`kwikibot-wiktionary` reads an English Wiktionary entry by its headings: its language sections, parts of
speech, definitions and categories. It also lays an entry out as the wiki's style guide says, edits it
where the layout puts things, and works out which page a term is on.

!!! note "Kotlin only"
    The npm package does not include `kwikibot-wiktionary` or Polyglossa's languages, so everything on
    this page is available from Kotlin only.

## Adding the module

The module is not part of the `kwikibot` umbrella, so a bot that wants it adds it:

```kotlin
dependencies {
    implementation("com.fenakhay.kwikibot:kwikibot-wiktionary:1.6.0")
}
```

It takes English Wiktionary's languages, families and scripts from
[Polyglossa](https://github.com/fenakhay/polyglossa), which it brings along. Bot scripts have both
already, imported with the rest.

## Reading an entry

`Entry.parse` reads a page's text, and an entry is indexed by language:

```kotlin
val page = wiki.pages.content(wiki.ref("volcano")) ?: return
val entry = Entry.parse(page.text)
val english = Language.of("en")

for (pos in entry[english]?.partsOfSpeech.orEmpty()) {
    println("${pos.name}: ${pos.headwords.map { it.title }} ${pos.definitions.size} definitions")
}
```

A language the entry has no section for is `null`.

## Languages, families and scripts

`Language`, `LanguageFamily` and `Script` come from Polyglossa, in the `com.fenakhay.polyglossa` package.
They are looked up by code or by name:

```kotlin
val english = Language.of("en")
english.family?.name                          // "Anglic"
english.ancestors.map { it.name }             // [Early Modern English]
Language.named("Old English")?.code           // "ang"
Language["xx"]                                // null: no such language
"ang" in Language                             // true
LanguageFamily.of("ine").protoLanguage?.name  // "Proto-Indo-European"
english.scripts.first().name                  // "Latin"
Script.named("Arabic")?.direction             // RIGHT_TO_LEFT
Script.of("Deva").nameFor(Language.of("mr"))  // "Balbodh"
Language.of("de").varieties.map { it.name }   // [Alsatian German, American German, …]
```

Polyglossa builds them from what `Module:JSON data` exports, so nothing is asked of the wiki. Polyglossa
releases a new version whenever Wiktionary's data changes, named for the day of the export, and a newer
one can replace the one kwikibot brings.

## Laying an entry out

`EntryNormalizer.ELE` lays an entry out as [WT:ELE](https://en.wiktionary.org/wiki/Wiktionary:Entry_layout)
says:

```kotlin
val tidied = EntryNormalizer.ELE.normalize(page.text)
val edit = if (tidied == page.text) null else Edit(tidied, "Entry layout per [[WT:ELE]]", minor = true)
```

It writes known headings in their own case, removes the `----` between language sections, puts
Translingual and English first and the other languages by name, and orders the headings before and after
the definitions as the layout does. A page already laid out right comes back as it was.

Each rule is a `LayoutPass` of its own: `EntryNormalizer.HEADING_NAMES`, `NO_SEPARATORS`,
`LANGUAGE_ORDER` and `HEADING_ORDER`. An `EntryNormalizer` built from a list of them applies only those.

The bundled script `wiktionary-layout` runs them over a page source, every rule unless `--rules` names some
of `headings`, `separators`, `languages` and `order`. It skips a page already laid out right, and its edits
are minor. `--guard all` stops an edit that would lose a category or leave a template open:

```bash
kwikibot run wiktionary-layout cat:English lemmas --limit 50 --guard all
kwikibot run wiktionary-layout --rules headings,separators transcludes:Template:en-noun --save
```

## Editing an entry

An entry is edited where the layout puts things, and written back with every other byte as it was.

```kotlin
val french = Language.of("fr")
val edited =
    Entry.parse(page.text).withLanguage(french).edit(french) { section ->
        section
            .withSection("Etymology", "{{inh+|fr|la|cattus}}.")
            .withSection("Noun", "{{fr-noun|m}}\n\n# [[cat]]")
            .withCategories(topic(french, "Cats"))
    }
Edit(edited.serialize(), "Add French", minor = false)
```

`withLanguage` adds a language section in the layout's order. `withSection` adds a heading before, among
or after the parts of speech, under a numbered etymology when there are several. A part of speech takes
`withDefinition`, and sections of its own such as `Synonyms` or `Translations`.

## Categories

Categories are named as Wiktionary's own templates name them. `cln(french, "nouns")` is
`{{cln|fr|nouns}}`, for `Category:French nouns`. `topic(french, "Food")` is `{{C|fr|Food}}`, for
`Category:fr:Food`. `categorize(french, "…")` is `{{cat}}`, with the name as it is.

An etymology-only language is named by its full language, as `Module:utilities/templates` does.

`LanguageSection.categorizations` reads those templates back, under any of their names (`{{topics}}`,
`{{catlangname}}`…), and `categories` lists what a section puts the page in, by name. `withCategories`
adds names to a template of the same kind already there, or adds a line of its own at the end of the
section.

## Where a term's page is

`TermPage` is the page a term is on, as `Module:links` works it out for `{{l}}`:

```kotlin
TermPage.of(Language.of("gem-pro"), "*fehu").title  // Reconstruction:Proto-Germanic/fehu
wiki.termPages(Language.of("la"), listOf("amō", "amāre")).map { it.title }  // [amo, amare]
```

`*fehu` of Proto-Germanic is on `Reconstruction:Proto-Germanic/fehu`, a term of an appendix-constructed
language is in the Appendix namespace, and an unattested language's term without a `*` is refused.
`TermPage.parse` reads a title back into its language and term.

Wiktionary also strips each language's diacritics from a page title, by rules only its modules run, so
`wiki.termPages(language, terms)` asks the wiki, many terms to a request.

## From the shell

`kwikibot wikt` does the same from a shell. `lang` looks a language up by code or name without asking a
wiki, `entry` shows an entry's languages, parts of speech, definitions and categories, and `page` shows
where terms are:

```bash
kwikibot wikt lang Old English
kwikibot wikt entry chat --language fr
kwikibot wikt page la amō amāre
```

With `--language`, `entry` shows only that language, its definitions included, and `--definitions`
shows the definitions of every language. See [The kwikibot tool](cli.md) for installing it.

## Inline modifiers

Many templates take a term's gloss, transliteration or qualifiers inside the term itself, as
[inline modifiers](https://en.wiktionary.org/wiki/Wiktionary:Inline_modifiers):
`Изабе́лла<tr:Izabɛ́lla><t:Isabelle>`. `InlineModifiers.parse` reads a value a bot picks, cut at commas
as Wiktionary cuts them when asked, and writes it back byte for byte:

```kotlin
val value = InlineModifiers.parse(template.parameter("2")!!.value, Split.COMMA)
value[0].termText  // Изабе́лла
value[0].gloss     // Isabelle: <t:…>, or <gloss:…>
value[0].with("t", "Isabel").plus("q", "rare").serialize()  // Изабе́лла<tr:Izabɛ́lla><t:Isabel><q:rare>
```

It knows nothing of which template or parameter takes modifiers, or which prefixes one allows; those are
the bot's to say.

It reads the wikitext as the wiki's parser does, so a template, a link, a comment or an HTML tag in a value
is one piece: `[[a,b]]` and `{{m|x|a,b}}` hold no separator, and `<sup>` is no modifier. `<<name:…>>`
inside a modifier is a sub-modifier, and `labels`, `references`, `genders` and the other standard prefixes
are read on request. A modifier whose own value takes modifiers, as `{{es-pr}}` writes a recording's label,
`<audio:Es-casa.ogg<a:Madrid>>`, is read with `nested`: its `termText` is the file, and `nested["a"]` the
label.

Where Wiktionary would read the value otherwise, the bot is told. `ignoredByWiktionary` says why a value
with HTML at its top has no modifiers on the wiki, and `problems` lists, with the position of each, the
text Wiktionary refuses, such as words between two modifiers. `check(ModifierSpec.LINK + ModifierSpec.Q)`
gives those problems and also each prefix the template does not take, for a template that takes the
`LINK` and `Q` groups. The groups are built from those of `Module:parameter utilities`.

A template's items are read with their numbered parameters too (`t2=` for the second item's gloss), and
moved between the two forms, leaving alone any item where that would be ambiguous:

```kotlin
template.items(first = 2, prefixes = setOf("t", "tr")).map { it.effective("t") }
template.withModifiersInline(first = 2, prefixes = setOf("t", "tr")).template  // {{syn|en|a<tr:y>|b<t:x>}}
```

`TermPrefix.of("la:cattus")` reads a term's language prefix, or a `w:` or `s:` one, as templates that take
them do.
