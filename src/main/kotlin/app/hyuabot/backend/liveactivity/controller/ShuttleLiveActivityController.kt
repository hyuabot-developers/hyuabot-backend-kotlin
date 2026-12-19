package app.hyuabot.backend.liveactivity.controller

import app.hyuabot.backend.liveactivity.domain.ShuttleLiveActivityRegisterRequest
import app.hyuabot.backend.liveactivity.domain.ShuttleLiveActivityRequestValidator
import app.hyuabot.backend.liveactivity.service.LiveActivityCapacityExceededException
import app.hyuabot.backend.liveactivity.service.ShuttleLiveActivityService
import app.hyuabot.backend.security.ClientIpResolver
import app.hyuabot.backend.security.FixedWindowCounter
import app.hyuabot.backend.utility.ResponseBuilder
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Duration

@RequestMapping("/api/v1/live-activity/shuttle")
@RestController
class ShuttleLiveActivityController(
    private val service: ShuttleLiveActivityService,
    private val clientIpResolver: ClientIpResolver,
    private val counter: FixedWindowCounter,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @PostMapping("")
    fun register(
        @RequestBody request: ShuttleLiveActivityRegisterRequest,
        httpRequest: HttpServletRequest,
    ): ResponseEntity<*> {
        val clientIp = clientIpResolver.resolve(httpRequest)
        if (clientIp != null && counter.increment("$RATE_KEY_PREFIX:$clientIp", RATE_WINDOW) > RATE_LIMIT) {
            logger.warn("Live Activity registration throttled for client {}", clientIp)
            return ResponseBuilder.response(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS")
        }
        ShuttleLiveActivityRequestValidator.rejectionReason(request)?.let { reason ->
            logger.warn("Rejected Live Activity registration from client {}: invalid {}", clientIp ?: "unknown", reason)
            return ResponseBuilder.response(HttpStatus.BAD_REQUEST, "INVALID_LIVE_ACTIVITY_REQUEST")
        }
        return try {
            ResponseBuilder.response(HttpStatus.CREATED, service.register(request))
        } catch (_: LiveActivityCapacityExceededException) {
            logger.error("Live Activity registration rejected: too many active registrations")
            ResponseBuilder.response(HttpStatus.SERVICE_UNAVAILABLE, "LIVE_ACTIVITY_CAPACITY_EXCEEDED")
        }
    }

    @DeleteMapping("/{key}")
    fun unregister(
        @PathVariable key: String,
    ): ResponseEntity<ResponseBuilder.Message> {
        service.unregister(key)
        return ResponseBuilder.response(HttpStatus.OK, "Live Activity registration removed.")
    }

    companion object {
        private const val RATE_KEY_PREFIX = "live-activity:register-rate"
        private val RATE_WINDOW: Duration = Duration.ofMinutes(10)
        private const val RATE_LIMIT = 30L
    }
}
