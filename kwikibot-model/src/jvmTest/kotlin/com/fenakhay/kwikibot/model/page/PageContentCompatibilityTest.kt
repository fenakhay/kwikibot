package com.fenakhay.kwikibot.model.page

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Instant

/** Code compiled against kwikibot 1.5 still finds `PageContent`'s constructor and `copy` as they were. */
class PageContentCompatibilityTest {

    private val ref = PageRef(WikiId("enwiktionary"), Title.Local(Namespace.MAIN, "volcano"))

    private val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")

    private val oldParameters =
        arrayOf(
            PageRef::class.java,
            Long::class.javaPrimitiveType,
            String::class.java,
            String::class.java,
            Instant::class.java,
            Title::class.java,
        )

    @Test
    fun `the constructor of 1_5 is still there and names nobody as the author`() {
        val made =
            PageContent::class
                .java
                .getConstructor(*oldParameters, marker)
                .newInstance(ref, 42L, "lava", "json", null, null, null)

        made shouldBe PageContent(ref, RevisionId(42), "lava", ContentModel.JSON)
        made.user shouldBe null
    }

    @Test
    fun `the constructor of 1_5 still fills in what its caller left out`() {
        val leftOut = CONTENT_MODEL or TIMESTAMP or REDIRECT_TARGET
        val made =
            PageContent::class
                .java
                .getConstructor(*oldParameters, Int::class.javaPrimitiveType, marker)
                .newInstance(ref, 42L, "lava", null, null, null, leftOut, null)

        made shouldBe PageContent(ref, RevisionId(42), "lava")
    }

    @Test
    fun `the copy of 1_5 is still there and keeps the author`() {
        val signed = PageContent(ref, RevisionId(42), "lava", user = "Fenakhay")
        val copy =
            PageContent::class.java.methods.single {
                it.name.startsWith("copy-") && it.parameterCount == oldParameters.size
            }

        val copied = copy.invoke(signed, ref, 43L, "magma", "wikitext", null, null) as PageContent

        copied shouldBe PageContent(ref, RevisionId(43), "magma", user = "Fenakhay")
    }

    private companion object {
        /** The bits a caller sets for the parameters it leaves to their defaults, by position. */
        const val CONTENT_MODEL = 1 shl 3
        const val TIMESTAMP = 1 shl 4
        const val REDIRECT_TARGET = 1 shl 5
    }
}
