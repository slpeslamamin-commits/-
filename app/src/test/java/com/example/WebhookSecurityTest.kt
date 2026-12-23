package com.example

import com.example.data.WebhookSecurityValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.UnknownHostException
import java.security.Principal
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection

class WebhookSecurityTest {

    private class FakeHttpsURLConnection(
        url: URL,
        private val statusCode: Int,
        private val throwOnOutput: Boolean = false
    ) : HttpsURLConnection(url) {
        val writtenBytes = ByteArrayOutputStream()
        var disconnected = false
        var capturedContentType: String? = null

        override fun connect() = Unit
        override fun disconnect() {
            disconnected = true
        }
        override fun usingProxy(): Boolean = false

        override fun setRequestProperty(key: String?, value: String?) {
            super.setRequestProperty(key, value)
            if (key.equals("Content-Type", ignoreCase = true)) {
                capturedContentType = value
            }
        }

        override fun getOutputStream(): OutputStream {
            if (throwOnOutput) throw IOException("simulated write failure")
            return writtenBytes
        }

        override fun getResponseCode(): Int = statusCode
        override fun getCipherSuite(): String = "TLS_AES_256_GCM_SHA384"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
        override fun getPeerPrincipal(): Principal = Principal { "cn=fake" }
        override fun getLocalPrincipal(): Principal? = null
    }

    private class FakePlainHttpURLConnection(url: URL) : HttpURLConnection(url) {
        var disconnected = false
        override fun connect() = Unit
        override fun disconnect() {
            disconnected = true
        }
        override fun usingProxy(): Boolean = false
    }

    private fun ip(literal: String): InetAddress = InetAddress.getByName(literal)

    private fun assertUrlRejected(url: String) {
        val result = runCatching { WebhookSecurityValidator.validateUrlSyntax(url) }
        assertTrue("Expected URL to be rejected: $url", result.isFailure)
        assertTrue(
            "Expected SecurityException for $url, got ${result.exceptionOrNull()}",
            result.exceptionOrNull() is SecurityException
        )
    }

    @Test
    fun validHttpsWebhookUrls_areAccepted() {
        val validUrls = listOf(
            "https://hook.make.com/abc123",
            "HTTPS://hooks.zapier.com/hooks/catch/12345/abcdef/",
            "https://my-instance.n8n.cloud:8443/webhook/rabti-post?source=app",
            "https://sub.domain.co.uk/v1/trigger#done",
            "  https://example.com/hook  "
        )
        for (url in validUrls) {
            val validated = WebhookSecurityValidator.validateUrlSyntax(url)
            assertEquals("https", validated.uri.scheme.lowercase())
            assertTrue(validated.host.isNotBlank())
        }
    }

    @Test
    fun insecureMalformedAndInternalWebhookUrls_areRejected() {
        val rejectedUrls = listOf(
            "",
            "   ",
            "http://hook.make.com/abc123",
            "ftp://example.com/hook",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "data:text/plain,hello",
            "https://",
            "https://user:pass@hook.make.com/abc",
            "https://hook.make.com@evil.com/abc",
            "https://localhost/hook",
            "https://localhost./hook",
            "https://app.localhost/hook",
            "https://printer.local/hook",
            "https://metadata.internal/hook",
            "https://router.home.arpa/hook",
            "https://ip6-localhost/hook",
            "https://127.0.0.1/hook",
            "https://169.254.169.254/latest/meta-data",
            "https://10.0.0.1/hook",
            "https://192.168.1.1/hook",
            "https://[::1]/hook",
            "https://[::ffff:127.0.0.1]/hook",
            "https://2130706433/hook",
            "https://0x7f000001/hook",
            "https://my-host/hook",
            "https://hook..make.com/abc",
            "https://-bad.make.com/abc",
            "https://bad-.make.com/abc",
            "https://hook.make.com./abc",
            "https://hook.make.com:0/abc",
            "https://hook.make.com:99999/abc",
            "https://hook.make.com/bad path",
            "https://hook.make.com\\@evil.com/abc",
            "https://hook.make.com/\u0000evil",
            "https://hook.make.com/" + "a".repeat(490)
        )
        rejectedUrls.forEach(::assertUrlRejected)
    }

    @Test
    fun disallowedIpv4AndIpv6Addresses_areBlocked() {
        val blockedIps = listOf(
            // IPv4 special/private/reserved
            "0.0.0.0",
            "0.1.2.3",
            "10.0.0.1",
            "10.255.255.254",
            "100.64.0.1",
            "100.127.255.255",
            "127.0.0.1",
            "127.5.6.7",
            "169.254.169.254",
            "172.16.0.1",
            "172.31.255.254",
            "192.0.0.1",
            "192.0.2.1",
            "192.168.1.1",
            "198.18.0.1",
            "198.51.100.1",
            "203.0.113.1",
            "224.0.0.1",
            "240.0.0.1",
            "255.255.255.255",
            // IPv6 special/private/mapped/compatible/NAT64 well-known
            "::",
            "::1",
            "::127.0.0.1",
            "::10.0.0.1",
            "::169.254.169.254",
            "::192.168.1.1",
            "::ffff:127.0.0.1",
            "::ffff:10.0.0.1",
            "::ffff:172.16.0.1",
            "::ffff:192.168.1.1",
            "::ffff:100.64.0.1",
            "::ffff:169.254.169.254",
            "64:ff9b::10.0.0.1",
            "64:ff9b::127.0.0.1",
            "64:ff9b::169.254.169.254",
            "64:ff9b::192.168.1.1",
            "fc00::1",
            "fd12:3456:789a::1",
            "fe80::1",
            "fec0::1",
            "ff02::1",
            "2001:db8::1",
            "100::1"
        )
        for (literal in blockedIps) {
            assertTrue(
                "Expected IP to be blocked: $literal",
                WebhookSecurityValidator.isDisallowedAddress(ip(literal))
            )
        }
    }

    @Test
    fun publicIpv4AndIpv6Addresses_areAllowed() {
        val allowedIps = listOf(
            "93.184.216.34",
            "1.1.1.1",
            "8.8.8.8",
            "100.63.255.255",
            "100.128.0.1",
            "172.15.255.255",
            "172.32.0.1",
            "2606:2800:220:1:248:1893:25c8:1946",
            "::93.184.216.34",
            "::ffff:93.184.216.34",
            "64:ff9b::93.184.216.34"
        )
        for (literal in allowedIps) {
            assertFalse(
                "Expected public IP to be allowed: $literal",
                WebhookSecurityValidator.isDisallowedAddress(ip(literal))
            )
        }
    }

    @Test
    fun nat64LocalUsePrefix_isBlockedAcrossRange() {
        val blockedNat64LocalUse = listOf(
            "64:ff9b:1::",
            "64:ff9b:1::1",
            "64:ff9b:1::127.0.0.1",
            "64:ff9b:1::10.0.0.1",
            "64:ff9b:1::192.168.1.1",
            "64:ff9b:1::169.254.169.254",
            "64:ff9b:1::93.184.216.34",
            "64:ff9b:1:0:1::1",
            "64:ff9b:1:ffff:ffff:ffff:ffff:ffff"
        )
        for (literal in blockedNat64LocalUse) {
            assertTrue(
                "Expected RFC 8215 NAT64 local-use IP to be blocked: $literal",
                WebhookSecurityValidator.isDisallowedAddress(ip(literal))
            )
        }

        // Adjacent prefix outside 64:ff9b:1::/48 should not be blocked by the RFC 8215 rule
        assertFalse(
            "Expected address outside 64:ff9b:1::/48 not to be blocked",
            WebhookSecurityValidator.isDisallowedAddress(ip("64:ff9b:2::1"))
        )
    }

    @Test
    fun validateResolvedHost_rejectsMixedPrivateEmptyAndUnresolvableResults() {
        val mixed = runCatching {
            WebhookSecurityValidator.validateResolvedHost("hook.example.com") {
                arrayOf(ip("93.184.216.34"), ip("169.254.169.254"))
            }
        }
        assertTrue(mixed.isFailure && mixed.exceptionOrNull() is SecurityException)

        val empty = runCatching {
            WebhookSecurityValidator.validateResolvedHost("hook.example.com") { emptyArray() }
        }
        assertTrue(empty.isFailure && empty.exceptionOrNull() is SecurityException)

        val failedDns = runCatching {
            WebhookSecurityValidator.validateResolvedHost("hook.example.com") {
                throw UnknownHostException("fail")
            }
        }
        assertTrue(failedDns.isFailure && failedDns.exceptionOrNull() is SecurityException)

        val ok = WebhookSecurityValidator.validateResolvedHost("hook.example.com") {
            arrayOf(ip("93.184.216.34"), ip("1.1.1.1"))
        }
        assertEquals(2, ok.size)
    }

    @Test
    fun dispatchWebhookPost_disablesRedirectsPreservesJsonPayloadAndDisconnects() {
        val payload = """{"title":"Launch","caption":"Hello","mediaType":"image","sourcePlatform":"instagram","targetPlatforms":["youtube"],"adaptedCaptions":{"youtube":"YT"},"scheduledDateKey":"2026-12-23","scheduledTimeLabel":"19:00","sentAtMillis":1700000000000}"""
        lateinit var fakeConn: FakeHttpsURLConnection

        val result = WebhookSecurityValidator.dispatchWebhookPost(
            rawUrl = "https://hook.make.com/abc123",
            jsonBody = payload,
            dnsResolver = { arrayOf(ip("93.184.216.34")) },
            connectionFactory = { url ->
                fakeConn = FakeHttpsURLConnection(url, statusCode = 200)
                fakeConn
            }
        )

        assertTrue(result.isSuccess)
        assertEquals(200, result.getOrNull())
        assertFalse("Redirects must be disabled", fakeConn.instanceFollowRedirects)
        assertFalse("Caches must be disabled", fakeConn.useCaches)
        assertEquals("POST", fakeConn.requestMethod)
        assertEquals(10_000, fakeConn.connectTimeout)
        assertEquals(15_000, fakeConn.readTimeout)
        assertEquals("application/json; charset=UTF-8", fakeConn.capturedContentType)
        assertEquals(payload, fakeConn.writtenBytes.toString(Charsets.UTF_8.name()))
        assertTrue("Connection must be disconnected", fakeConn.disconnected)
    }

    @Test
    fun dispatchWebhookPost_rejectsAllRedirectCodesWithoutFollowing() {
        val redirectCodes = listOf(301, 302, 303, 307, 308)
        for (code in redirectCodes) {
            lateinit var fakeConn: FakeHttpsURLConnection
            val result = WebhookSecurityValidator.dispatchWebhookPost(
                rawUrl = "https://hook.make.com/abc123",
                jsonBody = "{}",
                dnsResolver = { arrayOf(ip("93.184.216.34")) },
                connectionFactory = { url ->
                    fakeConn = FakeHttpsURLConnection(url, statusCode = code)
                    fakeConn
                }
            )
            assertTrue("Expected redirect HTTP $code to fail", result.isFailure)
            assertTrue(result.exceptionOrNull() is SecurityException)
            assertTrue(result.exceptionOrNull()?.message?.contains("redirects are not allowed") == true)
            assertFalse("Redirects must stay disabled for HTTP $code", fakeConn.instanceFollowRedirects)
            assertTrue("Connection must disconnect for HTTP $code", fakeConn.disconnected)
        }
    }

    @Test
    fun dispatchWebhookPost_rejectsPlainHttpConnectionAndDisconnectsOnError() {
        lateinit var plainConn: FakePlainHttpURLConnection
        val plainResult = WebhookSecurityValidator.dispatchWebhookPost(
            rawUrl = "https://hook.make.com/abc123",
            jsonBody = "{}",
            dnsResolver = { arrayOf(ip("93.184.216.34")) },
            connectionFactory = { url ->
                plainConn = FakePlainHttpURLConnection(url)
                plainConn
            }
        )
        assertTrue(plainResult.isFailure && plainResult.exceptionOrNull() is SecurityException)
        assertTrue("Plain HTTP connection must be disconnected", plainConn.disconnected)

        lateinit var failingConn: FakeHttpsURLConnection
        val ioResult = WebhookSecurityValidator.dispatchWebhookPost(
            rawUrl = "https://hook.make.com/abc123",
            jsonBody = "{}",
            dnsResolver = { arrayOf(ip("93.184.216.34")) },
            connectionFactory = { url ->
                failingConn = FakeHttpsURLConnection(url, statusCode = 200, throwOnOutput = true)
                failingConn
            }
        )
        assertTrue(ioResult.isFailure && ioResult.exceptionOrNull() is IOException)
        assertTrue("Connection must disconnect even on IOException", failingConn.disconnected)
    }

    @Test
    fun dispatchWebhookPost_blocksPrivateDnsBeforeOpeningConnection() {
        var connectionOpened = false
        val result = WebhookSecurityValidator.dispatchWebhookPost(
            rawUrl = "https://rebind-test.example.com/hook",
            jsonBody = "{}",
            dnsResolver = { arrayOf(ip("127.0.0.1")) },
            connectionFactory = { url ->
                connectionOpened = true
                FakeHttpsURLConnection(url, statusCode = 200)
            }
        )
        assertTrue(result.isFailure && result.exceptionOrNull() is SecurityException)
        assertFalse("Connection must never be opened when DNS resolves to a private IP", connectionOpened)
    }

    @Test
    fun dispatchWebhookPost_returnsFailureForHttp500AndDisconnects() {
        lateinit var fakeConn: FakeHttpsURLConnection
        val result = WebhookSecurityValidator.dispatchWebhookPost(
            rawUrl = "https://hook.make.com/abc123",
            jsonBody = "{}",
            dnsResolver = { arrayOf(ip("93.184.216.34")) },
            connectionFactory = { url ->
                fakeConn = FakeHttpsURLConnection(url, statusCode = 500)
                fakeConn
            }
        )
        assertTrue(result.isFailure && result.exceptionOrNull() is IllegalStateException)
        assertEquals("Webhook returned HTTP 500", result.exceptionOrNull()?.message)
        assertTrue(fakeConn.disconnected)
    }
}
