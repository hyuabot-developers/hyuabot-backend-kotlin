package app.hyuabot.backend.security

import io.micrometer.core.instrument.MeterRegistry
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.filter.OncePerRequestFilter
import java.net.Inet6Address
import java.net.InetAddress
import java.time.Duration

/**
 * Per-client-IP request limit for every endpoint except actuator.
 *
 * In observe mode (`enforce=false`) requests over the limit still pass; each one increments the
 * `http.client.rate_limit.exceeded` counter and the first one per IP and window is logged.
 * The filter fails open: without a public client IP, or when Redis errors, the request passes.
 * IPv6 clients are counted per /64, since one host usually owns the whole prefix.
 */
class ClientRateLimitFilter(
    private val clientIpResolver: ClientIpResolver,
    private val counter: FixedWindowCounter,
    private val meterRegistry: MeterRegistry,
    private val requestsPerMinute: Long,
    private val enforce: Boolean,
) : OncePerRequestFilter() {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun shouldNotFilter(request: HttpServletRequest): Boolean = request.requestURI.startsWith("/actuator")

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val clientIp = clientIpResolver.resolve(request)
        val count =
            clientIp?.let { ip ->
                runCatching { counter.increment("$KEY_PREFIX:${bucket(ip)}", WINDOW) }
                    .onFailure { log.debug("Rate limit counter unavailable", it) }
                    .getOrNull()
            }
        if (count == null || count <= requestsPerMinute) {
            filterChain.doFilter(request, response)
            return
        }

        meterRegistry.counter(METRIC, "enforced", enforce.toString()).increment()
        if (count == requestsPerMinute + 1) {
            log.warn("Client {} exceeded {} requests per minute (enforced={})", clientIp, requestsPerMinute, enforce)
        }
        if (!enforce) {
            filterChain.doFilter(request, response)
            return
        }
        response.status = HttpStatus.TOO_MANY_REQUESTS.value()
        response.setHeader(HttpHeaders.RETRY_AFTER, WINDOW.seconds.toString())
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.writer.write("""{"message":"TOO_MANY_REQUESTS"}""")
    }

    private fun bucket(ip: String): String {
        val address = InetAddress.ofLiteral(ip)
        if (address !is Inet6Address) return ip
        val prefix = address.address.copyOf(16).also { it.fill(0, 8, 16) }
        return InetAddress.getByAddress(prefix).hostAddress + "/64"
    }

    companion object {
        const val METRIC = "http.client.rate_limit.exceeded"
        private const val KEY_PREFIX = "rate:ip"
        private val WINDOW: Duration = Duration.ofMinutes(1)
    }
}
