package app.hyuabot.backend.appauth

import com.google.firebase.ErrorCode
import com.google.firebase.appcheck.AppCheckErrorCode
import com.google.firebase.appcheck.DecodedAppCheckToken
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.FirebaseAppCheckException
import com.google.firebase.appcheck.VerifyAppCheckTokenResponse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argThat
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class AppCheckVerifierTest {
    private val appCheck = mock<FirebaseAppCheck>()
    private val verifier = FirebaseAppCheckVerifier(appCheck)

    private fun response(alreadyConsumed: Boolean?) = VerifyAppCheckTokenResponse("app-id", mock<DecodedAppCheckToken>(), alreadyConsumed)

    private fun failure(code: AppCheckErrorCode?) = FirebaseAppCheckException(ErrorCode.INVALID_ARGUMENT, "failed", null, null, code)

    @Test
    @DisplayName("Consumes the token and returns the verified app ID")
    fun validToken() {
        doReturn(response(alreadyConsumed = false)).whenever(appCheck).verifyToken(eq("token"), any())

        assertEquals(AppCheckVerification.Valid("app-id"), verifier.verify("token"))
        verify(appCheck).verifyToken(eq("token"), argThat { consume.orElse(false) })
    }

    @Test
    @DisplayName("Treats a token without a consumption flag as valid")
    fun validTokenWithoutFlag() {
        doReturn(response(alreadyConsumed = null)).whenever(appCheck).verifyToken(any(), any())

        assertEquals(AppCheckVerification.Valid("app-id"), verifier.verify("token"))
    }

    @Test
    @DisplayName("Rejects a token that was already consumed")
    fun reusedToken() {
        doReturn(response(alreadyConsumed = true)).whenever(appCheck).verifyToken(any(), any())

        assertEquals(AppCheckVerification.Reused, verifier.verify("token"))
    }

    @Test
    @DisplayName("Maps invalid, malformed and expired tokens to Invalid")
    fun invalidTokens() {
        listOf(
            AppCheckErrorCode.INVALID_ARGUMENT,
            AppCheckErrorCode.INVALID_APP_CHECK_TOKEN,
            AppCheckErrorCode.APP_CHECK_TOKEN_EXPIRED,
        ).forEach { code ->
            doThrow(failure(code)).whenever(appCheck).verifyToken(any(), any())
            assertEquals(AppCheckVerification.Invalid, verifier.verify("token"), code.name)
        }
    }

    @Test
    @DisplayName("Maps Firebase outages and unexpected errors to Unavailable")
    fun unavailable() {
        listOf(failure(AppCheckErrorCode.INTERNAL_ERROR), failure(null), RuntimeException("network")).forEach { error ->
            doThrow(error).whenever(appCheck).verifyToken(any(), any())
            assertEquals(AppCheckVerification.Unavailable, verifier.verify("token"))
        }
    }

    @Test
    @DisplayName("The disabled verifier always reports Unavailable")
    fun disabled() {
        assertEquals(AppCheckVerification.Unavailable, DisabledAppCheckVerifier().verify("token"))
    }
}
