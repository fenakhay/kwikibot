package com.fenakhay.kwikibot.net.transport

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CertificateBundleTest {

    @Test
    fun `the bundle Debian keeps is used where it exists`() {
        assertEquals("/etc/ssl/certs/ca-certificates.crt", certificateBundle(variable = null) { true })
    }

    @Test
    fun `the openSUSE bundle is used where it is the only one`() {
        assertEquals(
            "/etc/ssl/ca-bundle.pem",
            certificateBundle(variable = null) { it == "/etc/ssl/ca-bundle.pem" },
        )
    }

    @Test
    fun `SSL_CERT_FILE wins over every known place`() {
        assertEquals("/opt/certs.pem", certificateBundle(variable = "/opt/certs.pem") { true })
    }

    @Test
    fun `a blank SSL_CERT_FILE is ignored`() {
        assertEquals(
            "/etc/pki/tls/certs/ca-bundle.crt",
            certificateBundle(variable = " ") { it == "/etc/pki/tls/certs/ca-bundle.crt" },
        )
    }

    @Test
    fun `libcurl keeps its default when no bundle is found`() {
        assertNull(certificateBundle(variable = null) { false })
    }

    @Test
    fun `the bundle on this machine is found`() {
        val found = certificateBundle(variable = null)
        assertEquals(found, CERTIFICATE_BUNDLES.firstOrNull { it == found })
    }
}
