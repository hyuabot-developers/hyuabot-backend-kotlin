package app.hyuabot.backend.shuttle

import app.hyuabot.backend.database.entity.ShuttleRouteStop
import app.hyuabot.backend.database.entity.ShuttleTemporaryTimetable
import app.hyuabot.backend.database.repository.ShuttleRouteRepository
import app.hyuabot.backend.database.repository.ShuttleRouteStopRepository
import app.hyuabot.backend.database.repository.ShuttleTemporaryTimetableRepository
import app.hyuabot.backend.shuttle.domain.ShuttleTemporaryTimetableRequest
import app.hyuabot.backend.shuttle.exception.DuplicateShuttleTemporaryTimetableException
import app.hyuabot.backend.shuttle.exception.InvalidShuttleTemporaryTimetableException
import app.hyuabot.backend.shuttle.exception.ShuttleRouteNotFoundException
import app.hyuabot.backend.shuttle.exception.ShuttleTemporaryTimetableNotFoundException
import app.hyuabot.backend.shuttle.service.ShuttleTemporaryTimetableService
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDate
import java.time.LocalTime
import java.util.Optional
import kotlin.test.assertEquals

class ShuttleTemporaryTimetableServiceTest {
    private val repository = mock<ShuttleTemporaryTimetableRepository>()
    private val routeRepository = mock<ShuttleRouteRepository>()
    private val routeStopRepository = mock<ShuttleRouteStopRepository>()
    private val service = ShuttleTemporaryTimetableService(repository, routeRepository, routeStopRepository)

    private val request =
        ShuttleTemporaryTimetableRequest(
            startDate = "2026-12-28",
            endDate = "2026-12-30",
            routeName = "DHDD",
            departureTime = "18:00:00",
        )

    private fun trip(
        seq: Int?,
        routeName: String = "DHDD",
        startDate: LocalDate = LocalDate.of(2026, 12, 28),
        time: LocalTime = LocalTime.of(18, 0),
    ) = ShuttleTemporaryTimetable(seq, routeName, startDate, LocalDate.of(2026, 12, 30), time)

    private fun stubRoute() {
        val shuttlecockStop = mock<ShuttleRouteStop>()
        whenever(routeRepository.existsById("DHDD")).thenReturn(true)
        whenever(routeStopRepository.findByRouteNameAndStopName("DHDD", "shuttlecock_o")).thenReturn(shuttlecockStop)
        whenever(repository.save(any<ShuttleTemporaryTimetable>())).thenAnswer { it.getArgument(0) }
    }

    private fun stubOverlapping(vararg trips: ShuttleTemporaryTimetable) {
        whenever(repository.findOverlapping("DHDD", LocalTime.of(18, 0), LocalDate.of(2026, 12, 28), LocalDate.of(2026, 12, 30)))
            .thenReturn(trips.toList())
    }

    @Test
    fun `lists trips by start date, time and route`() {
        val later = trip(1, startDate = LocalDate.of(2026, 12, 29))
        val evening = trip(2)
        val morning = trip(3, time = LocalTime.of(9, 0))
        val otherRoute = trip(4, routeName = "CDD")
        whenever(repository.findAll()).thenReturn(listOf(later, evening, morning, otherRoute))

        assertEquals(listOf(3, 4, 2, 1), service.getAll().map { it.seq })
    }

    @Test
    fun `creates a trip`() {
        stubRoute()

        val created = service.create(request)

        assertEquals("DHDD", created.routeName)
        assertEquals(LocalDate.of(2026, 12, 28), created.startDate)
        assertEquals(LocalDate.of(2026, 12, 30), created.endDate)
        assertEquals(LocalTime.of(18, 0), created.shuttlecockTime)
    }

    @Test
    fun `updates a trip without treating itself as a duplicate`() {
        stubRoute()
        val existing = trip(7, routeName = "CDD", startDate = LocalDate.of(2026, 12, 1), time = LocalTime.of(9, 0))
        whenever(repository.findById(7)).thenReturn(Optional.of(existing))
        stubOverlapping(existing)

        val updated = service.update(7, request)

        assertEquals("DHDD", updated.routeName)
        assertEquals(LocalDate.of(2026, 12, 28), updated.startDate)
        assertEquals(LocalDate.of(2026, 12, 30), updated.endDate)
        assertEquals(LocalTime.of(18, 0), updated.shuttlecockTime)
    }

    @Test
    fun `rejects an overlapping trip`() {
        stubRoute()
        whenever(repository.findById(7)).thenReturn(Optional.of(trip(7)))
        stubOverlapping(trip(8))

        assertThrows<DuplicateShuttleTemporaryTimetableException> { service.create(request) }
        assertThrows<DuplicateShuttleTemporaryTimetableException> { service.update(7, request) }
        verify(repository, never()).save(any<ShuttleTemporaryTimetable>())
    }

    @Test
    fun `rejects malformed and reversed values`() {
        val cases =
            mapOf(
                request.copy(startDate = "2026-02-30") to "LOCAL_DATE_NOT_VALID",
                request.copy(endDate = "tomorrow") to "LOCAL_DATE_NOT_VALID",
                request.copy(departureTime = "24:30:00") to "LOCAL_TIME_NOT_VALID",
                request.copy(startDate = "2026-12-31") to "INVALID_DATE_RANGE",
            )

        cases.forEach { (invalid, code) ->
            assertEquals(code, assertThrows<InvalidShuttleTemporaryTimetableException> { service.create(invalid) }.message)
        }
    }

    @Test
    fun `rejects an unknown route and a route that skips the shuttlecock stop`() {
        assertThrows<ShuttleRouteNotFoundException> { service.create(request) }

        whenever(routeRepository.existsById("DHDD")).thenReturn(true)
        val exception = assertThrows<InvalidShuttleTemporaryTimetableException> { service.create(request) }
        assertEquals("SHUTTLECOCK_STOP_NOT_IN_ROUTE", exception.message)
    }

    @Test
    fun `deletes a trip`() {
        val existing = trip(7)
        whenever(repository.findById(7)).thenReturn(Optional.of(existing))

        service.delete(7)

        verify(repository).delete(existing)
    }

    @Test
    fun `reports a missing trip`() {
        whenever(repository.findById(7)).thenReturn(Optional.empty())

        assertThrows<ShuttleTemporaryTimetableNotFoundException> { service.get(7) }
        assertThrows<ShuttleTemporaryTimetableNotFoundException> { service.update(7, request) }
        assertThrows<ShuttleTemporaryTimetableNotFoundException> { service.delete(7) }
    }
}
