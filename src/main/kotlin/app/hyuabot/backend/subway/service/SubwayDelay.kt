package app.hyuabot.backend.subway.service

import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * Delay of a train at the station it was last seen at: when the position was reported minus when the
 * timetable has the train at that station.
 *
 * Results outside [MIN_DELAY_MINUTES, MAX_DELAY_MINUTES] are discarded. They mean the train number was matched against
 * the wrong day type's timetable or against a different run, not a real delay.
 */
internal object SubwayDelay {
    const val MIN_DELAY_MINUTES = -10
    const val MAX_DELAY_MINUTES = 60

    private val serviceStartTime = LocalTime.of(4, 0)
    private const val SECONDS_PER_DAY = 24L * 60 * 60

    fun minutes(
        reportedAt: LocalTime,
        scheduledAt: LocalTime?,
    ): Int? {
        if (scheduledAt == null) return null
        val delay = ((serviceSeconds(reportedAt) - serviceSeconds(scheduledAt)) / 60.0).roundToInt()
        return delay.takeIf { it in MIN_DELAY_MINUTES..MAX_DELAY_MINUTES }
    }

    // Service days start at 04:00, so 00:10 belongs to the end of the previous day.
    private fun serviceSeconds(time: LocalTime): Long {
        val seconds = time.toSecondOfDay().toLong()
        return if (seconds >= serviceStartTime.toSecondOfDay()) seconds else seconds + SECONDS_PER_DAY
    }
}
