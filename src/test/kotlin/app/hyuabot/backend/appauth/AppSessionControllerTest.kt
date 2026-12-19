package app.hyuabot.backend.appauth

import app.hyuabot.backend.security.ClientIpResolver
import app.hyuabot.backend.security.FixedWindowCounter
import app.hyuabot.backend.utility.ResponseBuilder
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockHttpServletRequest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class AppSessionControllerTest {
    private val verifier = mock<AppCheckVerifier>()
    private val resolver = mock<ClientIpResolver>()
    private val counter = mock<FixedWindowCounter>()
    private val meterRegistry = SimpleMeterRegistry()
    private val now = Instant.parse("2026-12-19T09:00:00Z")
    private val tokenService =
        AppTokenService("dGVzdC1hcHAtdG9rZW4tc2VjcmV0LWZvci11bml0LXRlc3Rz", Duration.ofHours(24), Clock.fixed(now, ZoneOffset.UTC))
    private val allowedApps = AllowedApps(mapOf("android-app" to "android", "ios-app" to "ios"))
    private val installationId = "11111111-1111-1111-1111-111111111111"

    private fun controller(service: AppTokenService = tokenService) =
        AppSessionController(verifier, service, allowedApps, resolver, counter, meterRegistry, 20)

    private fun call(
        request: AppSessionRequest = AppSessionRequest("app-check-token", installationId),
        service: AppTokenService = tokenService,
    ) = controller(service).createSession(request, MockHttpServletRequest())

    private fun message(response: org.springframework.http.ResponseEntity<*>) = (response.body as ResponseBuilder.Message).message

    @Test
    @DisplayName("Issues an app token for a valid App Check token from an allowed app")
    fun issuesToken() {
        whenever(verifier.verify("app-check-token")).thenReturn(AppCheckVerification.Valid("ios-app"))

        val response = call()

        assertEquals(200, response.statusCode.value())
        val body = response.body as AppSessionResponse
        assertEquals("Bearer", body.tokenType)
        assertEquals(now.plus(Duration.ofHours(24)).toString(), body.expiresAt)
        // The platform comes from the verified app ID.
        val principal = tokenService.verify(body.token)
        assertEquals(AppPrincipal(UUID.fromString(installationId), "ios"), principal)
        assertEquals(UUID.fromString(installationId), principal?.installationId)
    }

    @Test
    @DisplayName("Rejects App Check results that do not yield a session")
    fun rejectsVerificationFailures() {
        mapOf(
            AppCheckVerification.Valid("someone-elses-app") to (403 to "APP_NOT_ALLOWED"),
            AppCheckVerification.Invalid to (401 to "INVALID_APP_CHECK_TOKEN"),
            AppCheckVerification.Reused to (401 to "APP_CHECK_TOKEN_REUSED"),
            AppCheckVerification.Unavailable to (503 to "APP_CHECK_UNAVAILABLE"),
        ).forEach { (verification, expected) ->
            whenever(verifier.verify(any())).thenReturn(verification)
            val response = call()
            assertEquals(expected, response.statusCode.value() to message(response), verification.toString())
        }
    }

    @Test
    @DisplayName("Rejects malformed requests before calling Firebase")
    fun rejectsMalformedRequests() {
        listOf(
            AppSessionRequest("token", "not-a-uuid"),
            AppSessionRequest("", installationId),
            AppSessionRequest("t".repeat(8193), installationId),
            AppSessionRequest(null, installationId),
            AppSessionRequest("token", null),
        ).forEach { request ->
            val response = call(request)
            assertEquals(400 to "INVALID_REQUEST", response.statusCode.value() to message(response))
        }
        verify(verifier, never()).verify(any())
    }

    @Test
    @DisplayName("Reports the endpoint as unavailable when no signing secret is configured")
    fun unavailableWithoutSecret() {
        val disabled = AppTokenService("", Duration.ofHours(24), Clock.systemUTC())

        val response = call(service = disabled)

        assertEquals(503 to "APP_SESSION_UNAVAILABLE", response.statusCode.value() to message(response))
        verify(verifier, never()).verify(any())
    }

    @Test
    @DisplayName("Limits session requests per client IP")
    fun rateLimited() {
        whenever(resolver.resolve(any())).thenReturn("203.0.113.7")
        whenever(counter.increment(any(), any())).thenReturn(20L, 21L)
        whenever(verifier.verify(any())).thenReturn(AppCheckVerification.Invalid)

        assertEquals(401, call().statusCode.value())
        val throttled = call()

        assertEquals(429 to "TOO_MANY_REQUESTS", throttled.statusCode.value() to message(throttled))
    }

    @Test
    @DisplayName("Only non-blank app IDs are allowed")
    fun allowedAppsIgnoreBlankIds() {
        val apps = AppAuthConfig().allowedApps(androidAppId = "", iosAppId = "ios-app")

        assertEquals(null, apps.platformOf(""))
        assertEquals("ios", apps.platformOf("ios-app"))
    }
}
