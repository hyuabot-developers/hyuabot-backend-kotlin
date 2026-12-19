package app.hyuabot.backend.auth

import app.hyuabot.backend.security.FixedWindowCounter
import org.springframework.stereotype.Component
import java.security.MessageDigest
import java.time.Duration

/**
 * Limits failed admin logins.
 *
 * Only failures are counted. The strict limits are keyed on the client IP, so an attacker
 * cannot lock a known admin out from elsewhere; the account-wide limit is deliberately loose
 * and only stops distributed guessing against one account.
 */
@Component
class LoginAttemptLimiter(
    private val counter: FixedWindowCounter,
) {
    data class Decision(
        val allowed: Boolean,
        val retryAfter: Duration = Duration.ZERO,
    )

    fun check(
        clientIp: String?,
        username: String,
    ): Decision {
        val blockedKey =
            keys(clientIp, username).firstOrNull { (key, limit) -> counter.count(key) >= limit }?.first
                ?: return Decision(allowed = true)
        return Decision(allowed = false, retryAfter = counter.remaining(blockedKey, WINDOW))
    }

    fun recordFailure(
        clientIp: String?,
        username: String,
    ) {
        keys(clientIp, username).forEach { (key, _) -> counter.increment(key, WINDOW) }
    }

    fun recordSuccess(
        clientIp: String?,
        username: String,
    ) {
        if (clientIp != null) counter.reset(ipAccountKey(clientIp, username))
    }

    private fun keys(
        clientIp: String?,
        username: String,
    ): List<Pair<String, Long>> =
        buildList {
            if (clientIp != null) {
                add(ipAccountKey(clientIp, username) to IP_ACCOUNT_LIMIT)
                add("$PREFIX:ip:$clientIp" to IP_LIMIT)
            }
            add("$PREFIX:account:${accountHash(username)}" to ACCOUNT_LIMIT)
        }

    private fun ipAccountKey(
        clientIp: String,
        username: String,
    ) = "$PREFIX:ip-account:$clientIp:${accountHash(username)}"

    // The username is attacker-controlled, so keys use a fixed-length hash of it.
    private fun accountHash(username: String): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(username.trim().lowercase().toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(32)

    companion object {
        private const val PREFIX = "login-fail"
        private val WINDOW: Duration = Duration.ofMinutes(15)
        const val IP_ACCOUNT_LIMIT = 5L
        const val IP_LIMIT = 30L
        const val ACCOUNT_LIMIT = 100L
    }
}
