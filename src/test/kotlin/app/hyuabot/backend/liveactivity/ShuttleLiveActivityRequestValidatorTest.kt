package app.hyuabot.backend.liveactivity

import app.hyuabot.backend.liveactivity.domain.ShuttleLiveActivityCheckpointRequest
import app.hyuabot.backend.liveactivity.domain.ShuttleLiveActivityRegisterRequest
import app.hyuabot.backend.liveactivity.domain.ShuttleLiveActivityRequestValidator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

class ShuttleLiveActivityRequestValidatorTest {
    private val now = Instant.parse("2026-12-19T09:00:00Z")

    private fun request(
        key: String = "shuttle_dormitory_o_DH_0910",
        pushToken: String = "a1".repeat(40),
        apnsEnvironment: String = "production",
        titleText: String = "셔틀콕 탑승",
        expiresAt: Instant = now.plus(Duration.ofMinutes(30)),
        checkpoints: List<ShuttleLiveActivityCheckpointRequest> =
            listOf(ShuttleLiveActivityCheckpointRequest("한대앞역", now.plus(Duration.ofMinutes(10)))),
        progressSegments: List<Int> = listOf(50, 50),
    ) = ShuttleLiveActivityRegisterRequest(
        key = key,
        pushToken = pushToken,
        apnsEnvironment = apnsEnvironment,
        alarmKind = "boarding",
        titleText = titleText,
        statusText = "status",
        dynamicIslandStatusText = "island",
        currentStopName = "current",
        nextStopName = "next",
        checkpointWaitingFormat = "%s waiting",
        checkpointApproachingFormat = "%s approaching",
        checkpointDepartedFormat = "%s departed",
        progressSegments = progressSegments,
        createdAt = now,
        expiresAt = expiresAt,
        checkpoints = checkpoints,
    )

    @Test
    @DisplayName("Accepts a request shaped like the iOS app's")
    fun acceptsValidRequest() {
        assertNull(ShuttleLiveActivityRequestValidator.rejectionReason(request(), now))
        assertNull(
            ShuttleLiveActivityRequestValidator.rejectionReason(request(apnsEnvironment = "development"), now),
        )
    }

    @Test
    @DisplayName("Rejects malformed or oversized fields")
    fun rejectsInvalidFields() {
        val cases =
            listOf(
                "key" to request(key = ""),
                "key" to request(key = "k".repeat(201)),
                "pushToken" to request(pushToken = "not-hex"),
                "pushToken" to request(pushToken = "ab"),
                "apnsEnvironment" to request(apnsEnvironment = "sandbox"),
                "text" to request(titleText = "t".repeat(501)),
                "checkpoints" to
                    request(checkpoints = List(51) { ShuttleLiveActivityCheckpointRequest("stop", now) }),
                "progressSegments" to request(progressSegments = List(51) { 1 }),
            )
        assertEquals(8, cases.size)
        cases.forEach { (reason, invalid) ->
            assertEquals(reason, ShuttleLiveActivityRequestValidator.rejectionReason(invalid, now))
        }
    }

    @Test
    @DisplayName("Rejects expiry times far in the past or future")
    fun rejectsExpiryOutOfRange() {
        assertEquals(
            "expiresAt",
            ShuttleLiveActivityRequestValidator.rejectionReason(request(expiresAt = now.minus(Duration.ofHours(1))), now),
        )
        assertEquals(
            "expiresAt",
            ShuttleLiveActivityRequestValidator.rejectionReason(request(expiresAt = now.plus(Duration.ofHours(13))), now),
        )
        assertNull(
            ShuttleLiveActivityRequestValidator.rejectionReason(request(expiresAt = now.minus(Duration.ofMinutes(5))), now),
        )
    }
}
