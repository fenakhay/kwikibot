package com.fenakhay.kwikibot.wiktionary

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.Test

/**
 * Values read as `parse_inline_modifiers` in `Module:parse utilities` read them on English Wiktionary, with
 * the standard comma as the separator: the cases are what the module gave for each value, and
 * `term_contains_top_level_html` for the values it takes as HTML.
 */
class InlineModifiersParityTest {

    private class Expected(val term: String, val modifiers: List<Pair<String, String>>)

    private sealed class Case(val value: String) {
        class Parsed(value: String, val terms: List<Expected>) : Case(value)

        class Html(value: String) : Case(value)

        class Refused(value: String) : Case(value)
    }

    @Test
    fun `every value is read as Wiktionary reads it`() {
        for (case in CASES) {
            val value = InlineModifiers.parse(case.value, Split.COMMA)
            value.serialize() shouldBe case.value
            when (case) {
                is Case.Html -> value.ignoredByWiktionary shouldNotBe null
                is Case.Refused ->
                    (value.problems.any { it.severity == Severity.ERROR } ||
                        value.items.any { term -> term.modifiers.any { it.isFlag } }) shouldBe true
                is Case.Parsed -> {
                    value.ignoredByWiktionary shouldBe null
                    value.problems.filter { it.severity == Severity.ERROR } shouldBe emptyList()
                    value.items.map { it.termText.replace("\\,", ",") } shouldBe case.terms.map { it.term }
                    value.items.map { term -> term.modifiers.map { it.prefix to it.text.orEmpty() } } shouldBe
                        case.terms.map { it.modifiers }
                }
            }
        }
    }

    private companion object {
        val CASES: List<Case> =
            listOf(
                Case.Parsed(
                    "Изабе́лла<tr:Izabɛ́lla><t:Isabelle>",
                    listOf(Expected("Изабе́лла", listOf("tr" to "Izabɛ́lla", "t" to "Isabelle"))),
                ),
                Case.Parsed(
                    "mit freundlichen Grüßen<t:with friendly greetings>," +
                        "mit freundlichem Gruß<t:with friendly greeting>",
                    listOf(
                        Expected("mit freundlichen Grüßen", listOf("t" to "with friendly greetings")),
                        Expected("mit freundlichem Gruß", listOf("t" to "with friendly greeting")),
                    ),
                ),
                Case.Parsed(
                    "Strasbourg, France<t:x>",
                    listOf(Expected("Strasbourg, France", listOf("t" to "x"))),
                ),
                Case.Parsed(
                    "a\\,b<t:x>,c",
                    listOf(Expected("a,b", listOf("t" to "x")), Expected("c", listOf())),
                ),
                Case.Parsed(
                    "[[a,b]]<t:x>,c",
                    listOf(Expected("[[a,b]]", listOf("t" to "x")), Expected("c", listOf())),
                ),
                Case.Parsed(
                    "a<q:x,y>,b",
                    listOf(Expected("a", listOf("q" to "x,y")), Expected("b", listOf())),
                ),
                Case.Parsed(
                    "foo<l:UK,Australia><ll:rare>",
                    listOf(Expected("foo", listOf("l" to "UK,Australia", "ll" to "rare"))),
                ),
                Case.Parsed(
                    "foo<l:regional,older <<non-rhotic,and,non-hoarse-horse>> speakers>",
                    listOf(
                        Expected(
                            "foo",
                            listOf("l" to "regional,older <<non-rhotic,and,non-hoarse-horse>> speakers"),
                        )
                    ),
                ),
                Case.Parsed(
                    "ˈben.do<ref:R1<<name:bendo>> !!! R2>",
                    listOf(Expected("ˈben.do", listOf("ref" to "R1<<name:bendo>> !!! R2"))),
                ),
                Case.Parsed(
                    "x<ref:R<<name:a>><<group:pron>>><ref:<<name:a>>>",
                    listOf(
                        Expected("x", listOf("ref" to "R<<name:a>><<group:pron>>", "ref" to "<<name:a>>"))
                    ),
                ),
                Case.Parsed(
                    "x<g:m , f><q:a><q:b>",
                    listOf(Expected("x", listOf("g" to "m , f", "q" to "a", "q" to "b"))),
                ),
                Case.Parsed(
                    "x<q:see <sup>1</sup>>",
                    listOf(Expected("x", listOf("q" to "see <sup>1</sup>"))),
                ),
                Case.Html("foo<sup>6</sup><t:x>"),
                Case.Html("x<foo bar><t:y>"),
                Case.Refused("foo<inh><bor>"),
                Case.Parsed("foo<t:>", listOf(Expected("foo", listOf("t" to "")))),
                Case.Parsed("foo<t:bar", listOf(Expected("foo<t:bar", listOf()))),
                Case.Refused("foo<t:a> x<tr:b>"),
                Case.Refused("foo<:x>"),
                Case.Parsed("plain term", listOf(Expected("plain term", listOf()))),
                Case.Parsed(
                    "a,b,c",
                    listOf(Expected("a", listOf()), Expected("b", listOf()), Expected("c", listOf())),
                ),
                Case.Parsed("a, b", listOf(Expected("a, b", listOf()))),
                Case.Parsed(
                    "a<t:x>,b<tr:y><t:z>,c",
                    listOf(
                        Expected("a", listOf("t" to "x")),
                        Expected("b", listOf("tr" to "y", "t" to "z")),
                        Expected("c", listOf()),
                    ),
                ),
                Case.Parsed("[[w:Foo|Foo]]<q:x>", listOf(Expected("[[w:Foo|Foo]]", listOf("q" to "x")))),
                Case.Parsed("x<t:a<b>c>", listOf(Expected("x", listOf("t" to "a<b>c")))),
                Case.Refused("x<t:1 > 2>"),
                Case.Parsed("x>y<t:z>", listOf(Expected("x>y", listOf("t" to "z")))),
                Case.Parsed("[x<t:y>]", listOf(Expected("[x<t:y>]", listOf()))),
                Case.Refused("a<t:x>b"),
                Case.Parsed("<t:x>", listOf(Expected("", listOf("t" to "x")))),
                Case.Parsed("x<t:y>,", listOf(Expected("x", listOf("t" to "y")), Expected("", listOf()))),
                Case.Parsed("x<q:a\\,b>", listOf(Expected("x", listOf("q" to "a\\,b")))),
                Case.Parsed("a\\,b", listOf(Expected("a,b", listOf()))),
                Case.Parsed(
                    "[[a]]<t:b>,[[c|d]]<t:e,f>",
                    listOf(Expected("[[a]]", listOf("t" to "b")), Expected("[[c|d]]", listOf("t" to "e,f"))),
                ),
                Case.Parsed(
                    "foo<pos:noun><lit:a, b><id:sense 1>",
                    listOf(Expected("foo", listOf("pos" to "noun", "lit" to "a, b", "id" to "sense 1"))),
                ),
                Case.Parsed(
                    "foo<sc:Latn><tr:-><ts:x y>",
                    listOf(Expected("foo", listOf("sc" to "Latn", "tr" to "-", "ts" to "x y"))),
                ),
                Case.Parsed("a<t:x><t:y>", listOf(Expected("a", listOf("t" to "x", "t" to "y")))),
                Case.Html("foo<<t:x>>"),
                Case.Refused("foo<t:x>>"),
                Case.Parsed("foo<<t:x>", listOf(Expected("foo<", listOf("t" to "x")))),
            )
    }
}
