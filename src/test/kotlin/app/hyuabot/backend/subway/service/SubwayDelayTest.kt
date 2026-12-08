package app.hyuabot.backend.subway.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalTime

class SubwayDelayTest {
    @Test
    fun `no timetable row means no delay`() {
        assertNull(SubwayDelay.minutes(LocalTime.of(9, 0), null))
    }

    @Test
    fun `late, on-time and early trains`() {
        assertEquals(6, SubwayDelay.minutes(LocalTime.of(20, 35, 13), LocalTime.of(20, 29)))
        assertEquals(0, SubwayDelay.minutes(LocalTime.of(9, 0, 20), LocalTime.of(9, 0)))
        assertEquals(-2, SubwayDelay.minutes(LocalTime.of(9, 0), LocalTime.of(9, 2)))
    }

    @Test
    fun `delay is rounded to the nearest minute`() {
        assertEquals(2, SubwayDelay.minutes(LocalTime.of(9, 1, 40), LocalTime.of(9, 0)))
        assertEquals(1, SubwayDelay.minutes(LocalTime.of(9, 1, 20), LocalTime.of(9, 0)))
    }

    @Test
    fun `delays outside the plausible window are discarded`() {
        assertEquals(SubwayDelay.MAX_DELAY_MINUTES, SubwayDelay.minutes(LocalTime.of(10, 0), LocalTime.of(9, 0)))
        assertNull(SubwayDelay.minutes(LocalTime.of(10, 1), LocalTime.of(9, 0)))
        assertEquals(SubwayDelay.MIN_DELAY_MINUTES, SubwayDelay.minutes(LocalTime.of(9, 0), LocalTime.of(9, 10)))
        assertNull(SubwayDelay.minutes(LocalTime.of(9, 0), LocalTime.of(9, 11)))
    }

    @Test
    fun `trains across midnight are compared within one service day`() {
        // Scheduled 23:55, reported 00:05 the next calendar day.
        assertEquals(10, SubwayDelay.minutes(LocalTime.of(0, 5), LocalTime.of(23, 55)))
        // Scheduled 00:10, reported 00:20, both after midnight.
        assertEquals(10, SubwayDelay.minutes(LocalTime.of(0, 20), LocalTime.of(0, 10)))
        // Wrong day type: a morning schedule matched against a night report is discarded, not a ~20 hour delay.
        assertNull(SubwayDelay.minutes(LocalTime.of(0, 20), LocalTime.of(6, 0)))
    }
}
