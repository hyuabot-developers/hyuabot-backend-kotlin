package app.hyuabot.backend.config

import app.hyuabot.backend.inquiry.sse.InquiryEventListener
import app.hyuabot.backend.inquiry.sse.InquiryEventPublisher
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.redis.connection.RedisStandaloneConfiguration
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.listener.ChannelTopic
import org.springframework.data.redis.listener.RedisMessageListenerContainer
import org.springframework.data.redis.serializer.StringRedisSerializer
import java.time.Duration

@Configuration
class RedisConfig(
    @param:Value("\${spring.data.redis.host}") private val host: String,
    @param:Value("\${spring.data.redis.port}") private val port: Int,
    // Lettuce waits 60 seconds by default; a hung Redis must not stall every request that touches it.
    @param:Value("\${redis.command-timeout:3s}") private val commandTimeout: Duration,
) {
    @Bean
    fun redisConnectionFactory(): LettuceConnectionFactory =
        LettuceConnectionFactory(
            RedisStandaloneConfiguration(host, port),
            LettuceClientConfiguration.builder().commandTimeout(commandTimeout).build(),
        )

    @Bean
    fun redisTemplate(): RedisTemplate<String, String> =
        RedisTemplate<String, String>().apply {
            connectionFactory = redisConnectionFactory()
            keySerializer = StringRedisSerializer()
            valueSerializer = StringRedisSerializer()
            hashKeySerializer = StringRedisSerializer()
            hashValueSerializer = StringRedisSerializer()
        }

    @Bean
    fun redisMessageListenerContainer(inquiryEventListener: InquiryEventListener): RedisMessageListenerContainer =
        RedisMessageListenerContainer().apply {
            setConnectionFactory(redisConnectionFactory())
            addMessageListener(inquiryEventListener, ChannelTopic(InquiryEventPublisher.CHANNEL))
        }
}
