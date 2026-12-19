package app.hyuabot.backend.appauth

import io.micrometer.core.instrument.MeterRegistry
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.web.filter.OncePerRequestFilter
import java.util.concurrent.ConcurrentHashMap

/**
 * Phase 1 of app authentication: records whether each request carries a valid app token,
 * without ever rejecting one. A valid token's principal is exposed as the request attribute
 * [PRINCIPAL_ATTRIBUTE]; it is deliberately not put into the Spring Security context, so it
 * cannot satisfy rules meant for admin users.
 *
 * Metric labels are bounded: route groups are fixed, platforms are allow-listed, and at most
 * [MAX_TRACKED_VERSIONS] version strings are tracked per pod.
 */
class AppTokenObservationFilter(
    private val appTokenService: AppTokenService,
    private val meterRegistry: MeterRegistry,
) : OncePerRequestFilter() {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val trackedVersions = ConcurrentHashMap.newKeySet<String>()

    override fun shouldNotFilter(request: HttpServletRequest): Boolean = request.requestURI.startsWith("/actuator")

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        try {
            observe(request)
        } catch (e: Exception) {
            logger.debug("App token observation failed", e)
        }
        filterChain.doFilter(request, response)
    }

    private fun observe(request: HttpServletRequest) {
        val header = request.getHeader(HttpHeaders.AUTHORIZATION)
        val principal = header?.takeIf { it.startsWith(BEARER_PREFIX) }?.let { appTokenService.verify(it.substring(BEARER_PREFIX.length)) }
        principal?.let { request.setAttribute(PRINCIPAL_ATTRIBUTE, it) }
        val state =
            when {
                header == null -> "absent"
                principal != null -> "valid"
                else -> "invalid"
            }
        meterRegistry
            .counter(
                METRIC,
                "state",
                state,
                "route",
                routeGroup(request.requestURI),
                "platform",
                principal?.platform ?: platformLabel(request.getHeader(PLATFORM_HEADER)),
                "version",
                versionLabel(request.getHeader(VERSION_HEADER)),
            ).increment()
    }

    private fun routeGroup(uri: String): String = ROUTE_GROUPS.firstOrNull { (prefix, _) -> uri.startsWith(prefix) }?.second ?: "other"

    private fun platformLabel(value: String?): String =
        value?.lowercase()?.takeIf { it in PLATFORMS } ?: if (value == null) "none" else "other"

    private fun versionLabel(value: String?): String {
        if (value == null) return "none"
        if (!VERSION_PATTERN.matches(value)) return "other"
        if (value in trackedVersions) return value
        // Concurrent first sightings may overshoot the cap slightly, which is harmless.
        if (trackedVersions.size >= MAX_TRACKED_VERSIONS) return "other"
        trackedVersions.add(value)
        return value
    }

    companion object {
        const val METRIC = "app.token.requests"
        const val PRINCIPAL_ATTRIBUTE = "appPrincipal"
        const val PLATFORM_HEADER = "X-App-Platform"
        const val VERSION_HEADER = "X-App-Version"
        const val MAX_TRACKED_VERSIONS = 50
        private const val BEARER_PREFIX = "Bearer "
        private val PLATFORMS = setOf("android", "ios", "watchos", "wearos")
        private val VERSION_PATTERN = Regex("""^\d{2}\.\d{1,2}\.\d{1,2}$""")
        private val ROUTE_GROUPS =
            listOf(
                "/graphql" to "graphql",
                "/api/v1/inquiry" to "inquiry",
                "/api/v1/presence" to "presence",
                "/api/v1/live-activity" to "live_activity",
                "/api/v1/analytics" to "analytics",
                "/api/v1/app" to "app",
            )
    }
}
