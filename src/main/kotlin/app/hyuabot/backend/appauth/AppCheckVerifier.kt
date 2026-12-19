package app.hyuabot.backend.appauth

import com.google.firebase.appcheck.AppCheckErrorCode
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.FirebaseAppCheckException
import com.google.firebase.appcheck.VerifyAppCheckTokenOptions
import org.slf4j.LoggerFactory

/** Result of verifying a Firebase App Check token. */
sealed interface AppCheckVerification {
    data class Valid(
        val appId: String,
    ) : AppCheckVerification

    /** Malformed, wrongly signed or expired token. */
    data object Invalid : AppCheckVerification

    /** The (limited-use) token was already exchanged once. */
    data object Reused : AppCheckVerification

    /** Firebase could not be reached or is not configured. */
    data object Unavailable : AppCheckVerification
}

fun interface AppCheckVerifier {
    fun verify(token: String): AppCheckVerification
}

class DisabledAppCheckVerifier : AppCheckVerifier {
    override fun verify(token: String): AppCheckVerification = AppCheckVerification.Unavailable
}

/**
 * Verifies App Check tokens with the Firebase Admin SDK and consumes them, so each limited-use
 * token can be exchanged for an app session only once.
 */
class FirebaseAppCheckVerifier(
    private val appCheck: FirebaseAppCheck,
) : AppCheckVerifier {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val consume = VerifyAppCheckTokenOptions.builder().setConsume(true).build()

    override fun verify(token: String): AppCheckVerification =
        try {
            val response = appCheck.verifyToken(token, consume)
            if (response.isAlreadyConsumed.orElse(false)) {
                AppCheckVerification.Reused
            } else {
                AppCheckVerification.Valid(response.appId)
            }
        } catch (e: FirebaseAppCheckException) {
            if (e.appCheckErrorCode in INVALID_TOKEN_CODES) {
                AppCheckVerification.Invalid
            } else {
                logger.error("App Check verification failed", e)
                AppCheckVerification.Unavailable
            }
        } catch (e: Exception) {
            logger.error("App Check verification failed", e)
            AppCheckVerification.Unavailable
        }

    companion object {
        private val INVALID_TOKEN_CODES =
            setOf(
                AppCheckErrorCode.INVALID_ARGUMENT,
                AppCheckErrorCode.INVALID_APP_CHECK_TOKEN,
                AppCheckErrorCode.APP_CHECK_TOKEN_EXPIRED,
            )
    }
}
