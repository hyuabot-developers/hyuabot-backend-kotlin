package app.hyuabot.backend.database.entity

import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ShuttleTemporaryTimetableTest {
    private val date = LocalDate.of(2026, 12, 28)

    private fun trip(seq: Int?) = ShuttleTemporaryTimetable(seq, "DHDD", date, date, LocalTime.of(18, 0))

    private fun view(
        seq: Int = 1,
        stop: String = "station",
        group: String = "CAMPUS",
    ) = ShuttleTemporaryTimetableView(seq, date, date, "DHDD", "DH", stop, LocalTime.of(18, 10), group)

    @Test
    fun `trips are equal by seq`() {
        val trip = trip(1)
        assertTrue(trip.equals(trip))
        assertEquals(trip, trip(1))
        assertEquals(trip.hashCode(), trip(2).hashCode())
        assertNotEquals(trip, trip(2))
        assertNotEquals(trip(null), trip(null))
        assertFalse(trip.equals(null))
        assertFalse(trip.equals("trip"))
    }

    @Test
    fun `view rows are equal by seq, stop and destination`() {
        val row = view()
        assertTrue(row.equals(row))
        assertEquals(row, view())
        assertEquals(row.hashCode(), view().hashCode())
        assertNotEquals(row, view(seq = 2))
        assertNotEquals(row, view(stop = "terminal"))
        assertNotEquals(row, view(group = "TERMINAL"))
        assertFalse(row.equals(null))
        assertFalse(row.equals("row"))
        assertEquals(date, row.startDate)
        assertEquals(date, row.endDate)
    }
}
