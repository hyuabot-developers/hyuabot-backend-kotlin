package app.hyuabot.backend.security

import io.micrometer.core.instrument.MeterRegistry
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered

@Configuration
class RateLimitConfig {
    // Registered once as a servlet filter, ahead of Spring Security, so throttled requests skip auth work.
    @Bean
    @ConditionalOnProperty(name = ["rate-limit.per-ip.enabled"], havingValue = "true", matchIfMissing = true)
    fun clientRateLimitFilter(
        clientIpResolver: ClientIpResolver,
        counter: FixedWindowCounter,
        meterRegistry: MeterRegistry,
        @Value("\${rate-limit.per-ip.requests-per-minute:600}") requestsPerMinute: Long,
        @Value("\${rate-limit.per-ip.enforce:false}") enforce: Boolean,
    ): FilterRegistrationBean<ClientRateLimitFilter> =
        FilterRegistrationBean(
            ClientRateLimitFilter(clientIpResolver, counter, meterRegistry, requestsPerMinute, enforce),
        ).apply {
            order = Ordered.HIGHEST_PRECEDENCE + 10
            addUrlPatterns("/*")
        }
}
