package app.hyuabot.backend.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.data.redis.core.RedisTemplate
import java.time.Duration

class FixedWindowCounterTest {
    private val redisTemplate = mock<RedisTemplate<String, String>>()
    private val counter = FixedWindowCounter(redisTemplate)

    @Test
    @DisplayName("remaining returns the key's TTL while the window is open")
    fun remainingWhileOpen() {
        whenever(redisTemplate.getExpire("key")).thenReturn(42L)
        assertEquals(Duration.ofSeconds(42), counter.remaining("key", Duration.ofMinutes(15)))
    }

    @Test
    @DisplayName("remaining falls back when the key has already expired")
    fun remainingAfterExpiry() {
        whenever(redisTemplate.getExpire("key")).thenReturn(-2L)
        assertEquals(Duration.ofMinutes(15), counter.remaining("key", Duration.ofMinutes(15)))
    }
}
