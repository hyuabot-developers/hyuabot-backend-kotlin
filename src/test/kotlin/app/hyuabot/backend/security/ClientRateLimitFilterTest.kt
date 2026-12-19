package app.hyuabot.backend.security

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class ClientRateLimitFilterTest {
    private val resolver = mock<ClientIpResolver>()
    private val meterRegistry = SimpleMeterRegistry()

    private class MutableClock(
        var now: Instant,
    ) : Clock() {
        override fun getZone() = ZoneOffset.UTC

        override fun withZone(zone: java.time.ZoneId?) = this

        override fun instant() = now
    }

    private val clock = MutableClock(Instant.parse("2026-12-19T09:00:15Z"))

    private fun filter(
        enforce: Boolean,
        maxTrackedClients: Int = ClientRateLimitFilter.MAX_TRACKED_CLIENTS,
    ) = ClientRateLimitFilter(resolver, meterRegistry, 2, enforce, clock, maxTrackedClients)

    private fun run(
        filter: ClientRateLimitFilter,
        uri: String = "/graphql",
    ): Pair<MockHttpServletResponse, MockFilterChain> {
        val response = MockHttpServletResponse()
        val chain = MockFilterChain()
        filter.doFilter(MockHttpServletRequest("POST", uri), response, chain)
        return response to chain
    }

    private fun passed(filter: ClientRateLimitFilter) = run(filter).second.request != null

    private fun exceeded(enforced: Boolean) =
        meterRegistry
            .find(ClientRateLimitFilter.METRIC)
            .tag("enforced", enforced.toString())
            .counter()
            ?.count() ?: 0.0

    @Test
    @DisplayName("Enforce mode rejects requests over the limit with 429 until the window ends")
    fun enforceModeRejects() {
        whenever(resolver.resolve(any())).thenReturn("203.0.113.7")
        val filter = filter(enforce = true)

        repeat(2) { assertEquals(true, passed(filter)) }
        val (response, chain) = run(filter)

        assertNull(chain.request)
        assertEquals(429, response.status)
        assertEquals("45", response.getHeader("Retry-After"))
        assertEquals("""{"message":"TOO_MANY_REQUESTS"}""", response.contentAsString)
        assertEquals(1.0, exceeded(enforced = true))
    }

    @Test
    @DisplayName("Observe mode passes over-limit requests and counts them")
    fun observeModePasses() {
        whenever(resolver.resolve(any())).thenReturn("203.0.113.7")
        val filter = filter(enforce = false)

        repeat(4) { assertEquals(true, passed(filter)) }
        assertEquals(2.0, exceeded(enforced = false))
    }

    @Test
    @DisplayName("Counts restart in the next one-minute window")
    fun windowRollsOver() {
        whenever(resolver.resolve(any())).thenReturn("203.0.113.7")
        val filter = filter(enforce = true)
        repeat(2) { passed(filter) }

        clock.now = clock.now.plus(Duration.ofMinutes(1))

        assertEquals(true, passed(filter))
    }

    @Test
    @DisplayName("Counts clients separately and IPv6 clients per /64")
    fun countsPerClient() {
        val filter = filter(enforce = true)
        whenever(resolver.resolve(any())).thenReturn("2001:db8:1:2:3:4:5:6")
        repeat(2) { passed(filter) }
        // Same /64, so it shares the exhausted count.
        whenever(resolver.resolve(any())).thenReturn("2001:db8:1:2:ffff::1")
        assertEquals(false, passed(filter))
        // Another client still has its own allowance.
        whenever(resolver.resolve(any())).thenReturn("198.51.100.4")
        assertEquals(true, passed(filter))
    }

    @Test
    @DisplayName("Stops tracking new clients once the cap is reached, but keeps counting tracked ones")
    fun capsTrackedClients() {
        val filter = filter(enforce = true, maxTrackedClients = 1)
        whenever(resolver.resolve(any())).thenReturn("203.0.113.7")
        repeat(2) { passed(filter) }
        assertEquals(false, passed(filter))

        whenever(resolver.resolve(any())).thenReturn("198.51.100.4")
        repeat(5) { assertEquals(true, passed(filter)) }
    }

    @Test
    @DisplayName("Passes requests without a public client IP and skips actuator")
    fun passesUnknownClientsAndActuator() {
        whenever(resolver.resolve(any())).thenReturn(null)
        repeat(5) { assertEquals(true, passed(filter(enforce = true))) }

        assertNotNull(run(filter(enforce = true), "/actuator/health").second.request)
        verify(resolver, org.mockito.kotlin.times(5)).resolve(any())
    }

    @Test
    @DisplayName("Uses the system clock by default")
    fun defaultClock() {
        whenever(resolver.resolve(any())).thenReturn("203.0.113.7")
        val filter = ClientRateLimitFilter(resolver, meterRegistry, 1, enforce = false)
        repeat(2) { assertEquals(true, passed(filter)) }
    }
}
