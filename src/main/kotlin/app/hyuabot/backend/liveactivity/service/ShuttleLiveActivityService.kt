package app.hyuabot.backend.liveactivity.service

import app.hyuabot.backend.liveactivity.domain.ShuttleLiveActivityRegisterRequest
import app.hyuabot.backend.liveactivity.domain.ShuttleLiveActivityRegisterResponse
import app.hyuabot.backend.liveactivity.domain.toState
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.scheduling.TaskScheduler
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledFuture

@Service
class ShuttleLiveActivityService(
    private val redisTemplate: RedisTemplate<String, String>,
    private val taskScheduler: TaskScheduler,
    private val apnsLiveActivityService: ApnsLiveActivityService,
) {
    private val scheduledTasks = ConcurrentHashMap<String, MutableList<ScheduledFuture<*>>>()

    internal var maxActiveRegistrations = MAX_ACTIVE_REGISTRATIONS

    fun register(request: ShuttleLiveActivityRegisterRequest): ShuttleLiveActivityRegisterResponse {
        // Every registration keeps up to 96 scheduled sends in memory; cap the total so an
        // unauthenticated client cannot exhaust it.
        scheduledTasks.entries.removeIf { (_, futures) -> futures.all { it.isDone } }
        if (!scheduledTasks.containsKey(request.key) && scheduledTasks.size >= maxActiveRegistrations) {
            throw LiveActivityCapacityExceededException()
        }
        unregister(request.key)
        val expiresAt = request.expiresAt
        val ttl = Duration.between(Instant.now(), expiresAt.plus(Duration.ofMinutes(10))).coerceAtLeast(Duration.ofMinutes(1))
        redisTemplate.opsForValue().set(redisKey(request.key), request.pushToken, ttl)

        val pushDates = pushDates(request)
        scheduledTasks[request.key] =
            pushDates
                .map { date ->
                    taskScheduler.schedule(
                        {
                            // The scheduled sends live in this pod's memory, but an unregister or a newer
                            // registration for the same key may be handled by another replica. Redis holds
                            // the current owner, so skip the send once this registration is no longer it.
                            if (redisTemplate.opsForValue().get(redisKey(request.key)) != request.pushToken) {
                                return@schedule
                            }
                            apnsLiveActivityService.sendUpdate(
                                token = request.pushToken,
                                apnsEnvironment = request.apnsEnvironment,
                                state = request.toState(Instant.now()),
                                staleDate = expiresAt,
                            )
                        },
                        date,
                    )
                }.toMutableList()

        apnsLiveActivityService.sendUpdate(request.pushToken, request.apnsEnvironment, request.toState(Instant.now()), expiresAt)
        return ShuttleLiveActivityRegisterResponse(request.key, pushDates.size)
    }

    fun unregister(key: String) {
        scheduledTasks.remove(key)?.forEach { it.cancel(false) }
        redisTemplate.delete(redisKey(key))
    }

    fun end(request: ShuttleLiveActivityRegisterRequest) {
        unregister(request.key)
        apnsLiveActivityService.sendEnd(request.pushToken, request.apnsEnvironment, request.toState(Instant.now()))
    }

    private fun pushDates(request: ShuttleLiveActivityRegisterRequest): List<Instant> {
        val now = Instant.now()
        val checkpointDates =
            request.checkpoints
                .flatMap { listOf(it.time.minusSeconds(60), it.time, it.time.plusSeconds(1)) }
        val periodicDates =
            generateSequence(now.plusSeconds(15)) { it.plusSeconds(15) }
                .takeWhile { it <= request.expiresAt.plusSeconds(60) }
                .toList()
        return (checkpointDates + periodicDates + request.expiresAt)
            .filter { it > now }
            .distinct()
            .sorted()
            .take(96)
    }

    private fun redisKey(key: String) = "live-activity:shuttle:$key"

    companion object {
        const val MAX_ACTIVE_REGISTRATIONS = 1000
    }
}

class LiveActivityCapacityExceededException : RuntimeException("Too many active Live Activity registrations")
