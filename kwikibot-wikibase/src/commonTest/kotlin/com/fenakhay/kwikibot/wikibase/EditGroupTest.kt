package com.fenakhay.kwikibot.wikibase

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

class EditGroupTest {

    @Test
    fun `a summary ends with the link EditGroups looks for`() {
        val group = EditGroup("89ead4fe")

        group.tag("adding a date of birth") shouldBe
            "adding a date of birth ([[:toolforge:editgroups/b/CB/89ead4fe|details]])"
        group.tag("") shouldBe "([[:toolforge:editgroups/b/CB/89ead4fe|details]])"
        group.url shouldBe "https://editgroups.toolforge.org/b/CB/89ead4fe/"
    }

    @Test
    fun `an id EditGroups would not recognise is refused`() {
        for (id in listOf("abc", "89EAD4FE", "89ead4fg", "0".repeat(33), "")) {
            assertFailsWith<IllegalArgumentException> { EditGroup(id) }
        }
        EditGroup("0".repeat(32)).id.length shouldBe 32
    }

    @Test
    fun `a random group has twelve hexadecimal digits and two are not the same`() {
        val group = EditGroup.random()

        group.id.matches(Regex("[0-9a-f]{12}")) shouldBe true
        group shouldNotBe EditGroup.random()
        group shouldBe EditGroup(group.id)
    }

    @Test
    fun `two groups with one id are the same group and nothing else is`() {
        val group = EditGroup("89ead4fe")

        setOf(group, EditGroup("89ead4fe"), EditGroup("89ead4ff")) shouldBe
            setOf(group, EditGroup("89ead4ff"))
        group.hashCode() shouldBe EditGroup("89ead4fe").hashCode()
        group.equals("89ead4fe") shouldBe false
        group.toString() shouldBe "EditGroup(89ead4fe)"
    }
}
