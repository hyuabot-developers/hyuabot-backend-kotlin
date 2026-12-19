package app.hyuabot.backend.security

import jakarta.servlet.http.HttpServletRequest
import org.springframework.stereotype.Component
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Resolves the public IP address of the client that sent a request.
 *
 * Both public ingresses (Nginx Proxy Manager on each node) overwrite `X-Real-IP` with the
 * address they received the connection from, so the header is trusted only when the request
 * itself arrived from a private address (the proxy, via ClusterIP or NodePort). The
 * client-controlled `X-Forwarded-For` header is never used.
 *
 * Returns null when no public address can be determined, so callers can skip per-IP limits
 * instead of accidentally applying them to the proxy address shared by every client.
 */
@Component
class ClientIpResolver {
    fun resolve(request: HttpServletRequest): String? {
        val peer = parseLiteral(request.remoteAddr) ?: return null
        val candidate =
            if (isNonPublic(peer)) {
                request.getHeader(REAL_IP_HEADER)?.trim()?.let(::parseLiteral) ?: return null
            } else {
                peer
            }
        return candidate.takeUnless(::isNonPublic)?.hostAddress
    }

    private fun parseLiteral(value: String?): InetAddress? {
        if (value.isNullOrBlank() || value.length > MAX_LITERAL_LENGTH) return null
        // Only IP literals are accepted; this never triggers a DNS lookup.
        return runCatching { InetAddress.ofLiteral(value) }.getOrNull()
    }

    private fun isNonPublic(address: InetAddress): Boolean {
        if (
            address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }
        val bytes = address.address
        return when (address) {
            // 100.64.0.0/10 carrier-grade NAT
            is Inet4Address -> bytes[0].toInt() and 0xFF == 100 && bytes[1].toInt() and 0xC0 == 64
            // fc00::/7 unique local
            is Inet6Address -> bytes[0].toInt() and 0xFE == 0xFC
            else -> true
        }
    }

    companion object {
        const val REAL_IP_HEADER = "X-Real-IP"
        private const val MAX_LITERAL_LENGTH = 64
    }
}
