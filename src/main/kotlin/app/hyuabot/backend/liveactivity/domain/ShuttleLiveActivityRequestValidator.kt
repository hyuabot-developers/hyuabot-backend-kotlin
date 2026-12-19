package app.hyuabot.backend.liveactivity.domain

import java.time.Duration
import java.time.Instant

/**
 * Bounds for Live Activity registrations. The endpoint is unauthenticated and every accepted
 * registration schedules APNs sends, so obviously malformed or oversized requests are rejected.
 * The limits are generous compared with what the iOS app sends.
 */
object ShuttleLiveActivityRequestValidator {
    private val APNS_ENVIRONMENTS = setOf("development", "production")
    private val PUSH_TOKEN_PATTERN = Regex("^[0-9a-fA-F]{32,512}$")
    private const val MAX_KEY_LENGTH = 200
    private const val MAX_TEXT_LENGTH = 500
    private const val MAX_LIST_SIZE = 50
    private val MAX_LIFETIME: Duration = Duration.ofHours(12)
    private val PAST_TOLERANCE: Duration = Duration.ofMinutes(10)

    /** Returns the reason the request is rejected, or null when it is acceptable. */
    fun rejectionReason(
        request: ShuttleLiveActivityRegisterRequest,
        now: Instant = Instant.now(),
    ): String? {
        val texts =
            listOf(
                request.alarmKind,
                request.titleText,
                request.statusText,
                request.dynamicIslandStatusText,
                request.currentStopName,
                request.nextStopName,
                request.checkpointWaitingFormat,
                request.checkpointApproachingFormat,
                request.checkpointDepartedFormat,
            ) + request.checkpoints.map { it.name }
        return when {
            request.key.isBlank() || request.key.length > MAX_KEY_LENGTH -> "key"
            !PUSH_TOKEN_PATTERN.matches(request.pushToken) -> "pushToken"
            request.apnsEnvironment !in APNS_ENVIRONMENTS -> "apnsEnvironment"
            texts.any { it.length > MAX_TEXT_LENGTH } -> "text"
            request.checkpoints.size > MAX_LIST_SIZE -> "checkpoints"
            request.progressSegments.size > MAX_LIST_SIZE -> "progressSegments"
            request.expiresAt.isBefore(now.minus(PAST_TOLERANCE)) -> "expiresAt"
            request.expiresAt.isAfter(now.plus(MAX_LIFETIME)) -> "expiresAt"
            else -> null
        }
    }
}
