package app.hyuabot.backend.appauth

import io.micrometer.core.instrument.MeterRegistry
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import java.time.Clock
import java.time.Duration

/** The Firebase app IDs whose App Check tokens are accepted, mapped to their platform. */
class AllowedApps(
    private val platformsByAppId: Map<String, String>,
) {
    fun platformOf(appId: String): String? = platformsByAppId[appId]
}

@Configuration
class AppAuthConfig {
    @Bean
    fun appTokenService(
        @Value("\${app-auth.token-secret:}") secret: String,
        @Value("\${app-auth.token-lifetime:24h}") lifetime: Duration,
    ): AppTokenService = AppTokenService(secret, lifetime, Clock.systemUTC())

    @Bean
    fun allowedApps(
        @Value("\${app-auth.allowed-apps.android:}") androidAppId: String,
        @Value("\${app-auth.allowed-apps.ios:}") iosAppId: String,
    ): AllowedApps =
        AllowedApps(
            mapOf(androidAppId to ANDROID, iosAppId to IOS).filterKeys { it.isNotBlank() },
        )

    // Observes app tokens on every request without rejecting anything; runs after the rate limit filter.
    @Bean
    fun appTokenObservationFilter(
        appTokenService: AppTokenService,
        meterRegistry: MeterRegistry,
    ): FilterRegistrationBean<AppTokenObservationFilter> =
        FilterRegistrationBean(AppTokenObservationFilter(appTokenService, meterRegistry)).apply {
            order = Ordered.HIGHEST_PRECEDENCE + 20
            addUrlPatterns("/*")
        }

    companion object {
        const val ANDROID = "android"
        const val IOS = "ios"
    }
}
