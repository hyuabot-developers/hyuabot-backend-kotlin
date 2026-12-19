package app.hyuabot.backend.security

import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.stereotype.Component
import java.time.Duration

/** Fixed-window counters in Redis, used for request throttling. */
@Component
class FixedWindowCounter(
    private val redisTemplate: RedisTemplate<String, String>,
) {
    private val incrementScript =
        DefaultRedisScript<Long>().apply {
            setScriptText(
                """
                local count = redis.call('INCR', KEYS[1])
                if count == 1 then
                    redis.call('EXPIRE', KEYS[1], ARGV[1])
                end
                return count
                """.trimIndent(),
            )
            resultType = Long::class.java
        }

    /** Increments the counter, starting a new window of [window] on the first hit. Returns the new count. */
    fun increment(
        key: String,
        window: Duration,
    ): Long = redisTemplate.execute(incrementScript, listOf(key), window.seconds.toString())!!

    fun count(key: String): Long = redisTemplate.opsForValue().get(key)?.toLongOrNull() ?: 0L

    /** Remaining lifetime of the window, or [fallback] when the key has no expiry. */
    fun remaining(
        key: String,
        fallback: Duration,
    ): Duration {
        // The key can expire between the limit check and this call (-2), so fall back.
        val seconds = redisTemplate.getExpire(key)
        return if (seconds > 0) Duration.ofSeconds(seconds) else fallback
    }

    fun reset(key: String) {
        redisTemplate.delete(key)
    }
}
