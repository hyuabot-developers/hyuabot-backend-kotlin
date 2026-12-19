package app.hyuabot.backend.appauth

import app.hyuabot.backend.security.ClientIpResolver
import app.hyuabot.backend.security.FixedWindowCounter
import app.hyuabot.backend.utility.ResponseBuilder
import io.micrometer.core.instrument.MeterRegistry
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Duration
import java.util.UUID

// Fields are nullable so a request with missing fields reaches validation instead of failing to bind.
data class AppSessionRequest(
    val appCheckToken: String?,
    val installationId: String?,
)

data class AppSessionResponse(
    val tokenType: String,
    val token: String,
    val expiresAt: String,
)

/**
 * Exchanges a Firebase App Check token for an app session token.
 *
 * Clients must send a limited-use App Check token: it is consumed here, so each one yields at
 * most one session. Only the hyuabot Android and iOS apps (`app-auth.allowed-apps`) are accepted,
 * and the platform comes from the verified app ID rather than from the client.
 */
@RestController
@RequestMapping("/api/v1/app")
class AppSessionController(
    private val appCheckVerifier: AppCheckVerifier,
    private val appTokenService: AppTokenService,
    private val allowedApps: AllowedApps,
    private val clientIpResolver: ClientIpResolver,
    private val counter: FixedWindowCounter,
    private val meterRegistry: MeterRegistry,
    // Generous because carrier NAT puts many devices behind one address, and devices renew sessions together after a release.
    @param:Value("\${app-auth.session-requests-per-ip:300}") private val sessionRequestsPerIp: Long,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @PostMapping("/session")
    fun createSession(
        @RequestBody request: AppSessionRequest,
        httpRequest: HttpServletRequest,
    ): ResponseEntity<*> {
        val clientIp = clientIpResolver.resolve(httpRequest)
        if (clientIp != null && counter.increment("$RATE_KEY_PREFIX:$clientIp", RATE_WINDOW) > sessionRequestsPerIp) {
            return reject(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS")
        }
        if (!appTokenService.enabled) return reject(HttpStatus.SERVICE_UNAVAILABLE, "APP_SESSION_UNAVAILABLE")

        val installationId = request.installationId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val appCheckToken = request.appCheckToken?.takeIf { it.isNotBlank() && it.length <= MAX_TOKEN_LENGTH }
        if (installationId == null || appCheckToken == null) {
            return reject(HttpStatus.BAD_REQUEST, "INVALID_REQUEST")
        }

        return when (val verification = appCheckVerifier.verify(appCheckToken)) {
            is AppCheckVerification.Valid -> {
                val platform =
                    allowedApps.platformOf(verification.appId)
                        ?: return reject(HttpStatus.FORBIDDEN, "APP_NOT_ALLOWED").also {
                            logger.warn("App Check token from unexpected app {}", verification.appId)
                        }
                val issued = appTokenService.issue(installationId, platform)
                meterRegistry.counter(METRIC, "result", "issued", "platform", platform).increment()
                ResponseBuilder.response(
                    HttpStatus.OK,
                    AppSessionResponse(tokenType = "Bearer", token = issued.token, expiresAt = issued.expiresAt.toString()),
                )
            }
            AppCheckVerification.Invalid -> reject(HttpStatus.UNAUTHORIZED, "INVALID_APP_CHECK_TOKEN")
            AppCheckVerification.Reused -> reject(HttpStatus.UNAUTHORIZED, "APP_CHECK_TOKEN_REUSED")
            AppCheckVerification.Unavailable -> reject(HttpStatus.SERVICE_UNAVAILABLE, "APP_CHECK_UNAVAILABLE")
        }
    }

    private fun reject(
        status: HttpStatus,
        message: String,
    ): ResponseEntity<ResponseBuilder.Message> {
        meterRegistry.counter(METRIC, "result", message.lowercase(), "platform", "none").increment()
        return ResponseBuilder.response(status, message)
    }

    companion object {
        const val METRIC = "app.session.requests"
        private const val RATE_KEY_PREFIX = "app-session:rate"
        private val RATE_WINDOW: Duration = Duration.ofMinutes(10)
        private const val MAX_TOKEN_LENGTH = 8192
    }
}
