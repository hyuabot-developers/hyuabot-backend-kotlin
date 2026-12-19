package app.hyuabot.backend.liveactivity

import app.hyuabot.backend.liveactivity.domain.ShuttleLiveActivityCheckpointRequest
import app.hyuabot.backend.liveactivity.domain.ShuttleLiveActivityRegisterRequest
import app.hyuabot.backend.liveactivity.domain.ShuttleLiveActivityRegisterResponse
import app.hyuabot.backend.liveactivity.service.LiveActivityCapacityExceededException
import app.hyuabot.backend.liveactivity.service.ShuttleLiveActivityService
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.random.Random

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ShuttleLiveActivityControllerTest {
    @MockitoBean
    private lateinit var service: ShuttleLiveActivityService

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var redisTemplate: RedisTemplate<String, String>

    @Test
    @DisplayName("Register Live Activity push token")
    fun register() {
        val request = registerRequest()
        doReturn(ShuttleLiveActivityRegisterResponse("key", 3)).whenever(service).register(request)

        mockMvc
            .perform(
                post("/api/v1/live-activity/shuttle")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)),
            ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.key").value("key"))
            .andExpect(jsonPath("$.scheduledPushCount").value(3))
    }

    @Test
    @DisplayName("Reject an invalid Live Activity registration")
    fun rejectInvalid() {
        val request = registerRequest().copy(apnsEnvironment = "sandbox")

        mockMvc
            .perform(
                post("/api/v1/live-activity/shuttle")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)),
            ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.message").value("INVALID_LIVE_ACTIVITY_REQUEST"))

        verify(service, never()).register(any())
    }

    @Test
    @DisplayName("Throttle Live Activity registrations per client IP")
    fun throttlePerClientIp() {
        val request = registerRequest()
        val clientIp = "198.51.100.${Random.nextInt(1, 255)}"
        redisTemplate.delete("live-activity:register-rate:$clientIp")
        doReturn(ShuttleLiveActivityRegisterResponse("key", 3)).whenever(service).register(any())
        val perform = {
            mockMvc.perform(
                post("/api/v1/live-activity/shuttle")
                    .with {
                        it.remoteAddr = "10.42.0.1"
                        it
                    }.header("X-Real-IP", clientIp)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)),
            )
        }

        repeat(30) { perform().andExpect(status().isCreated) }
        perform().andExpect(status().isTooManyRequests)
        redisTemplate.delete("live-activity:register-rate:$clientIp")
    }

    @Test
    @DisplayName("Report capacity exhaustion as service unavailable")
    fun capacityExceeded() {
        doThrow(LiveActivityCapacityExceededException()).whenever(service).register(any())

        mockMvc
            .perform(
                post("/api/v1/live-activity/shuttle")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(registerRequest())),
            ).andExpect(status().isServiceUnavailable)
    }

    @Test
    @DisplayName("Unregister Live Activity push token")
    fun unregister() {
        mockMvc
            .perform(delete("/api/v1/live-activity/shuttle/key"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.message").value("Live Activity registration removed."))

        verify(service).unregister("key")
    }

    private val now: Instant = Instant.now().truncatedTo(ChronoUnit.SECONDS)

    private fun registerRequest() =
        ShuttleLiveActivityRegisterRequest(
            key = "key",
            pushToken = "a1".repeat(40),
            apnsEnvironment = "development",
            alarmKind = "boarding",
            titleText = "title",
            statusText = "status",
            dynamicIslandStatusText = "island",
            currentStopName = "current",
            nextStopName = "next",
            checkpointWaitingFormat = "%s waiting",
            checkpointApproachingFormat = "%s approaching",
            checkpointDepartedFormat = "%s departed",
            progressSegments = listOf(100),
            createdAt = now,
            expiresAt = now.plusSeconds(600),
            checkpoints = listOf(ShuttleLiveActivityCheckpointRequest("current", now)),
        )
}
