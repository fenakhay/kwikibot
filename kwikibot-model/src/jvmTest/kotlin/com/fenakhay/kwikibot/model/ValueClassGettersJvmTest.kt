package com.fenakhay.kwikibot.model

import com.fenakhay.kwikibot.model.page.ContentModel
import com.fenakhay.kwikibot.model.title.Namespace
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * What a caller written in Java reads from the value classes through their getters, which Kotlin code,
 * holding the value itself, never calls.
 */
class ValueClassGettersJvmTest {

    @Test
    fun `Java code reads a namespace's number through its getter`() {
        Namespace::class.java.getMethod("getId").invoke(Namespace.CATEGORY) shouldBe 14
    }

    @Test
    fun `Java code reads a content model's name through its getter`() {
        ContentModel::class.java.getMethod("getId").invoke(ContentModel.SCRIBUNTO) shouldBe "Scribunto"
    }
}
