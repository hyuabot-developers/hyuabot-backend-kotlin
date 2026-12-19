package app.hyuabot.backend.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest

class ClientIpResolverTest {
    private val resolver = ClientIpResolver()

    private fun request(
        remoteAddr: String,
        realIp: String? = null,
        forwardedFor: String? = null,
    ) = MockHttpServletRequest().apply {
        this.remoteAddr = remoteAddr
        realIp?.let { addHeader("X-Real-IP", it) }
        forwardedFor?.let { addHeader("X-Forwarded-For", it) }
    }

    @Test
    @DisplayName("Trusts X-Real-IP when the request comes from a private proxy address")
    fun trustsRealIpBehindProxy() {
        assertEquals("203.0.113.7", resolver.resolve(request("10.42.0.1", realIp = "203.0.113.7")))
        assertEquals("203.0.113.7", resolver.resolve(request("172.17.0.1", realIp = " 203.0.113.7 ")))
        assertEquals("2001:db8:0:0:0:0:0:1", resolver.resolve(request("10.42.0.1", realIp = "2001:db8::1")))
    }

    @Test
    @DisplayName("Ignores X-Real-IP from a public peer and uses the peer address")
    fun ignoresHeaderFromPublicPeer() {
        assertEquals("198.51.100.20", resolver.resolve(request("198.51.100.20", realIp = "203.0.113.7")))
    }

    @Test
    @DisplayName("Never uses X-Forwarded-For")
    fun ignoresForwardedFor() {
        assertNull(resolver.resolve(request("10.42.0.1", forwardedFor = "203.0.113.7")))
    }

    @Test
    @DisplayName("Returns null when only private or invalid addresses are available")
    fun returnsNullForNonPublic() {
        assertNull(resolver.resolve(request("127.0.0.1")))
        assertNull(resolver.resolve(request("10.42.0.1")))
        assertNull(resolver.resolve(request("10.42.0.1", realIp = "10.0.0.5")))
        assertNull(resolver.resolve(request("10.42.0.1", realIp = "100.64.1.1")))
        assertNull(resolver.resolve(request("10.42.0.1", realIp = "fd00::1")))
        assertNull(resolver.resolve(request("10.42.0.1", realIp = "example.com")))
        assertNull(resolver.resolve(request("10.42.0.1", realIp = "203.0.113.7, 198.51.100.1")))
    }

    @Test
    @DisplayName("Classifies special-purpose ranges as non-public")
    fun classifiesSpecialRanges() {
        listOf("0.0.0.0", "169.254.1.1", "224.0.0.1", "100.100.1.1", "::1", "fe80::1").forEach {
            assertNull(resolver.resolve(request("10.42.0.1", realIp = it)), it)
        }
        listOf("100.1.2.3", "2001:db8::5").forEach {
            assertEquals(it.replace("::5", ":0:0:0:0:0:5"), resolver.resolve(request("10.42.0.1", realIp = it)), it)
        }
    }

    @Test
    @DisplayName("Rejects blank or oversized values")
    fun rejectsBlankOrOversized() {
        assertNull(resolver.resolve(request("")))
        assertNull(resolver.resolve(request("10.42.0.1", realIp = "   ")))
        assertNull(resolver.resolve(request("10.42.0.1", realIp = "1".repeat(65))))
    }
}
