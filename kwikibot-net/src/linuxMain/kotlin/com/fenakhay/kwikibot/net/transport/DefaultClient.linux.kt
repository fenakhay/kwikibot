package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.net.environmentVariable
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.curl.Curl
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

internal actual fun defaultClient(
    settings: HttpSettings,
    configure: HttpClientConfig<*>.() -> Unit,
): HttpClient =
    HttpClient(Curl) {
        engine { caInfo = certificateBundle() }
        configure()
    }

/**
 * The file of trusted certificates to give libcurl, or `null` to leave it its own default.
 *
 * The libcurl built into the binary looks for the bundle only where Debian keeps it, so on a system that
 * keeps it elsewhere, as openSUSE does, it trusts no server and every request fails. `SSL_CERT_FILE` names
 * the bundle when it is set, as it does for OpenSSL; otherwise the first of [CERTIFICATE_BUNDLES] that
 * [exists] is used.
 */
internal fun certificateBundle(
    variable: String? = environmentVariable("SSL_CERT_FILE"),
    exists: (String) -> Boolean = { SystemFileSystem.exists(Path(it)) },
): String? = variable?.takeIf { it.isNotBlank() } ?: CERTIFICATE_BUNDLES.firstOrNull(exists)

/**
 * Where the common distributions keep their bundle of trusted certificates: Debian, Ubuntu, Arch and Alpine;
 * Fedora and RHEL; openSUSE; the extracted bundle of Fedora's trust store; and the one LibreSSL systems use.
 */
internal val CERTIFICATE_BUNDLES: List<String> =
    listOf(
        "/etc/ssl/certs/ca-certificates.crt",
        "/etc/pki/tls/certs/ca-bundle.crt",
        "/etc/ssl/ca-bundle.pem",
        "/etc/pki/ca-trust/extracted/pem/tls-ca-bundle.pem",
        "/etc/ssl/cert.pem",
    )

/**
 * Curl reports a request that fails as an `IllegalStateException` naming libcurl's error, and its timeouts as
 * an `IOException`.
 */
internal actual fun isConnectionFailure(failure: Throwable): Boolean =
    failure is IOException || failure is IllegalStateException
