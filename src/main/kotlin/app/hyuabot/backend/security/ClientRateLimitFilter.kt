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
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Per-client-IP request limit for every endpoint except actuator.
 *
 * Counts are kept in this pod's memory per one-minute window, so the limit applies per replica.
 * Redis is not used: it runs on a single node and the extra round trip added 5-10 ms to every
 * request on the other node.
 *
 * In observe mode (`enforce=false`) requests over the limit still pass; each one increments the
 * `http.client.rate_limit.exceeded` counter and the first one per IP and window is logged.
 * Requests without a public client IP pass. IPv6 clients are counted per /64.
 */
class ClientRateLimitFilter(
    private val clientIpResolver: ClientIpResolver,
    private val meterRegistry: MeterRegistry,
    private val requestsPerMinute: Long,
    private val enforce: Boolean,
    private val clock: Clock = Clock.systemUTC(),
    private val maxTrackedClients: Int = MAX_TRACKED_CLIENTS,
) : OncePerRequestFilter() {
    private val log = LoggerFactory.getLogger(javaClass)

    private class Window(
        val minute: Long,
    ) {
        val counts = ConcurrentHashMap<String, AtomicLong>()
    }

    private val window = AtomicReference(Window(currentMinute()))

    override fun shouldNotFilter(request: HttpServletRequest): Boolean = request.requestURI.startsWith("/actuator")

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val clientIp = clientIpResolver.resolve(request)
        val count = clientIp?.let { increment(bucket(it)) }
        if (count == null || count <= requestsPerMinute) {
            filterChain.doFilter(request, response)
            return
        }

        meterRegistry.counter(METRIC, "enforced", enforce.toString()).increment()
        if (count == requestsPerMinute + 1) {
            log.warn("Client {} exceeded {} requests per minute on this pod (enforced={})", clientIp, requestsPerMinute, enforce)
        }
        if (!enforce) {
            filterChain.doFilter(request, response)
            return
        }
        response.status = HttpStatus.TOO_MANY_REQUESTS.value()
        response.setHeader(HttpHeaders.RETRY_AFTER, secondsUntilNextWindow().toString())
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.writer.write("""{"message":"TOO_MANY_REQUESTS"}""")
    }

    /** Returns the count in the current window, or null when too many clients are already tracked. */
    private fun increment(bucket: String): Long? {
        val minute = currentMinute()
        val current = window.get()
        // Only one thread's new window wins; the others use whichever window is current.
        if (current.minute != minute) window.compareAndSet(current, Window(minute))
        val counts = window.get().counts
        if (counts.size >= maxTrackedClients && !counts.containsKey(bucket)) return null
        return counts.computeIfAbsent(bucket) { AtomicLong() }.incrementAndGet()
    }

    private fun currentMinute(): Long = clock.millis() / MILLIS_PER_MINUTE

    private fun secondsUntilNextWindow(): Long = (MILLIS_PER_MINUTE - clock.millis() % MILLIS_PER_MINUTE + 999) / 1000

    private fun bucket(ip: String): String {
        val address = InetAddress.ofLiteral(ip)
        if (address !is Inet6Address) return ip
        val prefix = address.address.copyOf(16).also { it.fill(0, 8, 16) }
        return InetAddress.getByAddress(prefix).hostAddress + "/64"
    }

    companion object {
        const val METRIC = "http.client.rate_limit.exceeded"
        const val MAX_TRACKED_CLIENTS = 100_000
        private const val MILLIS_PER_MINUTE = 60_000L
    }
}
