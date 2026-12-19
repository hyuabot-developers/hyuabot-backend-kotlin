package app.hyuabot.backend.config

import app.hyuabot.backend.appauth.AppCheckVerifier
import app.hyuabot.backend.appauth.DisabledAppCheckVerifier
import app.hyuabot.backend.appauth.FirebaseAppCheckVerifier
import app.hyuabot.backend.inquiry.push.FirebaseMessagingWrapper
import app.hyuabot.backend.inquiry.push.NoopFirebaseMessagingWrapper
import app.hyuabot.backend.inquiry.push.RealFirebaseMessagingWrapper
import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.messaging.FirebaseMessaging
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.io.FileInputStream

@Configuration
class FirebaseConfig(
    @param:Value("\${firebase.enabled:false}") private val enabled: Boolean,
    @param:Value("\${firebase.credentials-path:}") private val credentialsPath: String,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    // One Firebase app shared by FCM and App Check; null when Firebase is disabled or fails to start.
    private val app: FirebaseApp? by lazy {
        if (!enabled || credentialsPath.isBlank()) {
            logger.info("Firebase disabled")
            return@lazy null
        }
        try {
            val credentials = FileInputStream(credentialsPath).use { GoogleCredentials.fromStream(it) }
            val options =
                FirebaseOptions
                    .builder()
                    .setCredentials(credentials)
                    // App Check verification runs on the request thread; never wait indefinitely.
                    .setConnectTimeout(TIMEOUT_MILLIS)
                    .setReadTimeout(TIMEOUT_MILLIS)
                    .build()
            FirebaseApp.getApps().firstOrNull { it.name == APP_NAME } ?: FirebaseApp.initializeApp(options, APP_NAME)
        } catch (e: Exception) {
            logger.error("Failed to initialize Firebase", e)
            null
        }
    }

    @Bean
    fun firebaseMessagingWrapper(): FirebaseMessagingWrapper =
        app?.let { RealFirebaseMessagingWrapper(FirebaseMessaging.getInstance(it)) }
            ?: NoopFirebaseMessagingWrapper().also { logger.info("Using noop FCM wrapper") }

    @Bean
    fun appCheckVerifier(): AppCheckVerifier =
        app?.let { FirebaseAppCheckVerifier(FirebaseAppCheck.getInstance(it)) }
            ?: DisabledAppCheckVerifier().also { logger.info("App Check verification unavailable") }

    companion object {
        private const val APP_NAME = "inquiry"
        private const val TIMEOUT_MILLIS = 5_000
    }
}
