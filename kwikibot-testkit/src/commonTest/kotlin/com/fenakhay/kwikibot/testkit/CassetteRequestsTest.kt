package com.fenakhay.kwikibot.testkit

import io.kotest.matchers.shouldBe
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.content.ByteArrayContent
import kotlin.test.Test

/** What a cassette compares a request by when its body is one the library's own client does not send. */
class CassetteRequestsTest {

    private val action = listOf("action" to "upload")

    private val multipart = ContentType.MultiPart.FormData.withParameter("boundary", "xyz")

    private fun recorded(body: String, type: ContentType?): RecordedRequest {
        val bytes = body.encodeToByteArray()
        val request =
            HttpRequestBuilder()
                .apply {
                    method = HttpMethod.Post
                    url("https://test.example.org/w/api.php?action=upload")
                    setBody(ByteArrayContent(bytes, type))
                }
                .build()
        return recordedRequestOf(request, bytes)
    }

    @Test
    fun `a body sent with no content type is compared by its text`() {
        recorded("title=Lava", null) shouldBe
            RecordedRequest("POST", "https://test.example.org/w/api.php", action, body = "title=Lava")
    }

    @Test
    fun `a body of plain text is kept as it was sent`() {
        recorded("""{"rev_id": 1}""", ContentType.Text.Plain).body shouldBe """{"rev_id": 1}"""
    }

    @Test
    fun `a body called JSON that does not parse is kept as it was sent`() {
        recorded("{not json", ContentType.Application.Json).body shouldBe "{not json"
    }

    @Test
    fun `a multipart body that names no boundary has neither fields nor files`() {
        recorded("lava", ContentType.MultiPart.FormData) shouldBe
            RecordedRequest("POST", "https://test.example.org/w/api.php", action)
    }

    @Test
    fun `a multipart body its boundary is never found in has neither fields nor files`() {
        recorded("x", multipart).params shouldBe action
        recorded("a body longer than the boundary", multipart).params shouldBe action
    }

    @Test
    fun `a multipart part that names no field is a field with an empty name`() {
        val body = "--xyz\r\nContent-Disposition: form-data\r\n\r\nlava\r\n--xyz--\r\n"

        recorded(body, multipart).params shouldBe listOf("" to "lava") + action
    }
}
