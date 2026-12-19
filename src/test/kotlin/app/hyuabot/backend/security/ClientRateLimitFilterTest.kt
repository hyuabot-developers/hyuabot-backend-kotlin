package app.hyuabot.backend.security

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse

class ClientRateLimitFilterTest {
    private val resolver = mock<ClientIpResolver>()
    private val counter = mock<FixedWindowCounter>()
    private val meterRegistry = SimpleMeterRegistry()

    private fun filter(enforce: Boolean) = ClientRateLimitFilter(resolver, counter, meterRegistry, 2, enforce)

    private fun run(
        filter: ClientRateLimitFilter,
        uri: String = "/graphql",
    ): Pair<MockHttpServletResponse, MockFilterChain> {
        val response = MockHttpServletResponse()
        val chain = MockFilterChain()
        filter.doFilter(MockHttpServletRequest("POST", uri), response, chain)
        return response to chain
    }

    private fun exceeded(enforced: Boolean) =
        meterRegistry
            .find(ClientRateLimitFilter.METRIC)
            .tag("enforced", enforced.toString())
            .counter()
            ?.count() ?: 0.0

    @Test
    @DisplayName("Passes requests within the limit")
    fun passesWithinLimit() {
        whenever(resolver.resolve(any())).thenReturn("203.0.113.7")
        whenever(counter.increment(eq("rate:ip:203.0.113.7"), any())).thenReturn(2L)

        val (response, chain) = run(filter(enforce = true))

        assertNotNull(chain.request)
        assertEquals(200, response.status)
    }

    @Test
    @DisplayName("Observe mode passes over-limit requests and counts them")
    fun observeModePasses() {
        whenever(resolver.resolve(any())).thenReturn("203.0.113.7")
        whenever(counter.increment(any(), any())).thenReturn(3L, 4L)
        val filter = filter(enforce = false)

        assertNotNull(run(filter).second.request)
        assertNotNull(run(filter).second.request)
        assertEquals(2.0, exceeded(enforced = false))
    }

    @Test
    @DisplayName("Enforce mode rejects over-limit requests with 429")
    fun enforceModeRejects() {
        whenever(resolver.resolve(any())).thenReturn("203.0.113.7")
        whenever(counter.increment(any(), any())).thenReturn(3L)

        val (response, chain) = run(filter(enforce = true))

        assertNull(chain.request)
        assertEquals(429, response.status)
        assertEquals("60", response.getHeader("Retry-After"))
        assertEquals("""{"message":"TOO_MANY_REQUESTS"}""", response.contentAsString)
        assertEquals(1.0, exceeded(enforced = true))
    }

    @Test
    @DisplayName("Fails open without a public client IP or when Redis errors")
    fun failsOpen() {
        whenever(resolver.resolve(any())).thenReturn(null)
        assertNotNull(run(filter(enforce = true)).second.request)
        verify(counter, never()).increment(any(), any())

        whenever(resolver.resolve(any())).thenReturn("203.0.113.7")
        doThrow(RuntimeException("redis down")).whenever(counter).increment(any(), any())
        assertNotNull(run(filter(enforce = true)).second.request)
    }

    @Test
    @DisplayName("Counts IPv6 clients per /64 prefix")
    fun bucketsIpv6ByPrefix() {
        whenever(resolver.resolve(any())).thenReturn("2001:db8:1:2:3:4:5:6")
        doReturn(1L).whenever(counter).increment(eq("rate:ip:2001:db8:1:2:0:0:0:0/64"), any())

        assertNotNull(run(filter(enforce = true)).second.request)
        verify(counter).increment(eq("rate:ip:2001:db8:1:2:0:0:0:0/64"), any())
    }

    @Test
    @DisplayName("Skips actuator endpoints")
    fun skipsActuator() {
        assertNotNull(run(filter(enforce = true), "/actuator/health").second.request)
        verify(resolver, never()).resolve(any())
    }
}
