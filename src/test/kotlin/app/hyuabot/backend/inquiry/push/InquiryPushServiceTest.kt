package app.hyuabot.backend.inquiry.push

import app.hyuabot.backend.adminpush.NotifierClient
import app.hyuabot.backend.database.entity.DevicePushToken
import app.hyuabot.backend.database.repository.DevicePushTokenRepository
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argThat
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.ZonedDateTime
import java.util.UUID

@ExtendWith(MockitoExtension::class)
class InquiryPushServiceTest {
    @Mock lateinit var tokenRepository: DevicePushTokenRepository

    @Mock lateinit var apnsSender: ApnsInquirySender

    @Mock lateinit var fcmWrapper: FirebaseMessagingWrapper

    @Mock lateinit var notifierClient: NotifierClient

    @InjectMocks lateinit var service: InquiryPushService

    private val installationId: UUID = UUID.fromString("11111111-1111-1111-1111-111111111111")
    private val threadId: UUID = UUID.fromString("22222222-2222-2222-2222-222222222222")

    @Test
    @DisplayName("registerToken upserts atomically so concurrent registrations cannot violate the unique constraint")
    fun registerUpserts() {
        service.registerToken(installationId, "APNS", "tok", "IOS")
        verify(tokenRepository).upsert(eq(installationId), eq("IOS"), eq("APNS"), eq("tok"), any())
        verify(tokenRepository, never()).save(any<DevicePushToken>())
    }

    @Test
    @DisplayName("unregisterToken deletes a registration owned by the installation")
    fun unregister() {
        whenever(tokenRepository.findByProviderAndToken("APNS", "tok")).thenReturn(registration(installationId))
        service.unregisterToken(installationId, "APNS", "tok")
        verify(tokenRepository).deleteByProviderAndToken("APNS", "tok")
    }

    @Test
    @DisplayName("unregisterToken ignores a registration owned by another installation")
    fun unregisterOtherInstallation() {
        val other = UUID.fromString("33333333-3333-3333-3333-333333333333")
        whenever(tokenRepository.findByProviderAndToken("APNS", "tok")).thenReturn(registration(other))
        service.unregisterToken(installationId, "APNS", "tok")
        verify(tokenRepository, never()).deleteByProviderAndToken(any(), any())
    }

    @Test
    @DisplayName("unregisterToken does nothing when the token is not registered")
    fun unregisterMissing() {
        whenever(tokenRepository.findByProviderAndToken("APNS", "tok")).thenReturn(null)
        service.unregisterToken(installationId, "APNS", "tok")
        verify(tokenRepository, never()).deleteByProviderAndToken(any(), any())
    }

    private fun registration(owner: UUID) =
        DevicePushToken(
            installationId = owner,
            platform = "IOS",
            provider = "APNS",
            token = "tok",
            createdAt = ZonedDateTime.now(),
            updatedAt = ZonedDateTime.now(),
        )

    @Test
    @DisplayName("notifyAdminMessage does nothing when no tokens")
    fun notifyNone() {
        whenever(tokenRepository.findByInstallationId(installationId)).thenReturn(emptyList())
        service.notifyAdminMessage(installationId, threadId, "title", "body")
        verify(apnsSender, never()).sendAlert(any(), any(), any(), any())
        verify(fcmWrapper, never()).send(any(), any(), any(), any())
    }

    @Test
    @DisplayName("notifyAdminMessage dispatches by provider")
    fun notifyDispatch() {
        val tokens =
            listOf(
                token(1L, "APNS", "apns-token"),
                token(2L, "FCM", "fcm-token"),
                token(3L, "OTHER", "other-token"),
            )
        whenever(tokenRepository.findByInstallationId(installationId)).thenReturn(tokens)
        service.notifyAdminMessage(installationId, threadId, "title", "preview")
        verify(apnsSender).sendAlert("apns-token", threadId.toString(), "title", "preview")
        verify(fcmWrapper).send(
            eq("fcm-token"),
            eq("title"),
            eq("preview"),
            argThat { this["type"] == "inquiry" && this["threadId"] == threadId.toString() },
        )
    }

    @Test
    @DisplayName("notifyAdminMessage swallows sender exceptions")
    fun notifySwallowException() {
        val tokens = listOf(token(1L, "APNS", "apns-token"), token(2L, "FCM", "fcm-token"))
        whenever(tokenRepository.findByInstallationId(installationId)).thenReturn(tokens)
        whenever(apnsSender.sendAlert(any(), any(), any(), any())).thenThrow(RuntimeException("apns-fail"))
        whenever(fcmWrapper.send(any(), any(), any(), any())).thenThrow(RuntimeException("fcm-fail"))
        service.notifyAdminMessage(installationId, threadId, "t", "b")
    }

    @Test
    @DisplayName("notifyAdminInquiry sends a web push notification")
    fun notifyAdminInquiry() {
        service.notifyAdminInquiry(threadId, "문의 내용")
        verify(notifierClient).notifyInquiry(
            argThat {
                title == "새 문의가 도착했어요" &&
                    body == "문의 내용" &&
                    url == "/inquiry?threadId=$threadId" &&
                    tag == "inquiry:$threadId"
            },
        )
    }

    @Test
    @DisplayName("notifyAdminInquiry swallows notifier exceptions")
    fun notifyAdminInquirySwallowException() {
        whenever(notifierClient.notifyInquiry(any())).thenThrow(RuntimeException("push-fail"))
        service.notifyAdminInquiry(threadId, "문의 내용")
    }

    private fun token(
        id: Long,
        provider: String,
        token: String,
    ) = DevicePushToken(
        id = id,
        installationId = installationId,
        platform = if (provider == "APNS") "IOS" else "ANDROID",
        provider = provider,
        token = token,
        createdAt = ZonedDateTime.now(),
        updatedAt = ZonedDateTime.now(),
    )
}
