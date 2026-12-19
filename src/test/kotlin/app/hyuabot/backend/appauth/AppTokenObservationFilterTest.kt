package app.hyuabot.backend.appauth

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import java.util.UUID

class AppTokenObservationFilterTest {
    private val tokenService = mock<AppTokenService>()
    private val meterRegistry = SimpleMeterRegistry()
    private val filter = AppTokenObservationFilter(tokenService, meterRegistry)
    private val principal = AppPrincipal(UUID.fromString("11111111-1111-1111-1111-111111111111"), "ios")

    private fun run(
        uri: String = "/graphql",
        authorization: String? = null,
        platform: String? = null,
        version: String? = null,
    ): Pair<MockHttpServletRequest, MockFilterChain> {
        val request =
            MockHttpServletRequest("POST", uri).apply {
                authorization?.let { addHeader("Authorization", it) }
                platform?.let { addHeader("X-App-Platform", it) }
                version?.let { addHeader("X-App-Version", it) }
            }
        val chain = MockFilterChain()
        filter.doFilter(request, MockHttpServletResponse(), chain)
        return request to chain
    }

    private fun count(vararg tags: String) =
        meterRegistry
            .find(AppTokenObservationFilter.METRIC)
            .tags(*tags)
            .counters()
            .sumOf { it.count() }

    @Test
    @DisplayName("Records a valid token and exposes its principal without rejecting anything")
    fun validToken() {
        whenever(tokenService.verify("good")).thenReturn(principal)

        val (request, chain) = run(authorization = "Bearer good", platform = "android", version = "26.12.17")

        assertNotNull(chain.request)
        assertEquals(principal, request.getAttribute(AppTokenObservationFilter.PRINCIPAL_ATTRIBUTE))
        // The platform comes from the verified token, not from the header.
        assertEquals(1.0, count("state", "valid", "route", "graphql", "platform", "ios", "version", "26.12.17"))
    }

    @Test
    @DisplayName("Records absent and invalid tokens and still passes the request")
    fun absentAndInvalidTokens() {
        whenever(tokenService.verify("bad")).thenReturn(null)

        assertNotNull(run().second.request)
        val (request, chain) = run(authorization = "Bearer bad")
        run(authorization = "Basic abc")

        assertNotNull(chain.request)
        assertNull(request.getAttribute(AppTokenObservationFilter.PRINCIPAL_ATTRIBUTE))
        assertEquals(1.0, count("state", "absent", "platform", "none", "version", "none"))
        assertEquals(2.0, count("state", "invalid"))
    }

    @Test
    @DisplayName("Groups routes into a fixed set of labels")
    fun routeGroups() {
        mapOf(
            "/graphql" to "graphql",
            "/api/v1/inquiry/threads/me" to "inquiry",
            "/api/v1/presence/shuttle" to "presence",
            "/api/v1/live-activity/shuttle/abc" to "live_activity",
            "/api/v1/analytics/watch/events" to "analytics",
            "/api/v1/app/session" to "app",
            "/api/v1/user/token" to "other",
        ).forEach { (uri, group) ->
            run(uri = uri)
            assertEquals(1.0, count("route", group), uri)
        }
    }

    @Test
    @DisplayName("Bounds platform and version labels")
    fun boundedLabels() {
        run(platform = "iOS")
        run(platform = "symbian")
        run(version = "not-a-version")
        assertEquals(1.0, count("platform", "ios"))
        assertEquals(1.0, count("platform", "other"))
        assertEquals(1.0, count("version", "other"))

        repeat(AppTokenObservationFilter.MAX_TRACKED_VERSIONS) { run(version = "26.01.${it + 1}") }
        run(version = "26.01.1")
        run(version = "27.01.01")
        assertEquals(2.0, count("version", "26.01.1"), "an already tracked version keeps its label")
        assertEquals(2.0, count("version", "other"), "new versions beyond the cap are grouped")
    }

    @Test
    @DisplayName("Never fails the request when observation throws, and skips actuator")
    fun failsOpen() {
        doThrow(RuntimeException("boom")).whenever(tokenService).verify(any())
        assertNotNull(run(authorization = "Bearer token").second.request)

        assertNotNull(run(uri = "/actuator/health", authorization = "Bearer token").second.request)
        verify(tokenService, org.mockito.kotlin.times(1)).verify(any())
        verify(tokenService, never()).issue(any(), any())
    }
}
