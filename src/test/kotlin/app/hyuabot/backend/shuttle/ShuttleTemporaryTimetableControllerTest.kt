package app.hyuabot.backend.shuttle

import app.hyuabot.backend.database.entity.ShuttleTemporaryTimetable
import app.hyuabot.backend.shuttle.controller.ShuttleTemporaryTimetableController
import app.hyuabot.backend.shuttle.domain.ShuttleTemporaryTimetableRequest
import app.hyuabot.backend.shuttle.domain.ShuttleTemporaryTimetableResponse
import app.hyuabot.backend.shuttle.exception.DuplicateShuttleTemporaryTimetableException
import app.hyuabot.backend.shuttle.exception.InvalidShuttleTemporaryTimetableException
import app.hyuabot.backend.shuttle.exception.ShuttleRouteNotFoundException
import app.hyuabot.backend.shuttle.exception.ShuttleTemporaryTimetableNotFoundException
import app.hyuabot.backend.shuttle.service.ShuttleTemporaryTimetableService
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertEquals

class ShuttleTemporaryTimetableControllerTest {
    private val service = mock<ShuttleTemporaryTimetableService>()
    private val controller = ShuttleTemporaryTimetableController(service)
    private val mockMvc: MockMvc = MockMvcBuilders.standaloneSetup(controller).build()
    private val request = ShuttleTemporaryTimetableRequest("2026-12-28", "2026-12-30", "DHDD", "18:00:00")
    private val response = ShuttleTemporaryTimetableResponse(1_000_000_000, "2026-12-28", "2026-12-30", "DHDD", "18:00:00")

    private fun trip(seq: Int?) =
        ShuttleTemporaryTimetable(seq, "DHDD", LocalDate.of(2026, 12, 28), LocalDate.of(2026, 12, 30), LocalTime.of(18, 0))

    @Test
    fun `serves create, read, update and delete`() {
        val seq = 1_000_000_000
        whenever(service.getAll()).thenReturn(listOf(trip(seq)))
        whenever(service.get(seq)).thenReturn(trip(seq))
        whenever(service.create(request)).thenReturn(trip(seq))
        whenever(service.update(seq, request)).thenReturn(trip(seq))

        assertEquals(listOf(response), controller.getAll().result)
        assertEquals(response, controller.get(seq))
        val created = controller.create(request)
        assertEquals(HttpStatus.CREATED, created.statusCode)
        assertEquals(response, created.body)
        assertEquals(response, controller.update(seq, request))
        assertEquals(HttpStatus.NO_CONTENT, controller.delete(seq).statusCode)
        verify(service).delete(seq)

        whenever(service.get(2)).thenReturn(trip(null))
        assertThrows<IllegalArgumentException> { controller.get(2) }
    }

    @Test
    fun `writes trips as JSON`() {
        whenever(service.getAll()).thenReturn(listOf(trip(1_000_000_000)))

        mockMvc
            .perform(get("/api/v1/shuttle/temporary-timetable"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.result[0].seq").value(1_000_000_000))
            .andExpect(jsonPath("$.result[0].startDate").value("2026-12-28"))
            .andExpect(jsonPath("$.result[0].endDate").value("2026-12-30"))
            .andExpect(jsonPath("$.result[0].routeName").value("DHDD"))
            .andExpect(jsonPath("$.result[0].departureTime").value("18:00:00"))
    }

    @Test
    fun `maps failures to status codes and messages`() {
        val cases =
            listOf(
                Triple(ShuttleTemporaryTimetableNotFoundException(), 404, "SHUTTLE_TEMPORARY_TIMETABLE_NOT_FOUND"),
                Triple(ShuttleRouteNotFoundException(), 404, "SHUTTLE_ROUTE_NOT_FOUND"),
                Triple(InvalidShuttleTemporaryTimetableException("INVALID_DATE_RANGE"), 400, "INVALID_DATE_RANGE"),
                Triple(DuplicateShuttleTemporaryTimetableException(), 409, "DUPLICATE_SHUTTLE_TEMPORARY_TIMETABLE"),
            )

        cases.forEach { (exception, code, message) ->
            reset(service)
            whenever(service.create(any())).doThrow(exception)
            mockMvc
                .perform(
                    post("/api/v1/shuttle/temporary-timetable")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """{"startDate":"2026-12-28","endDate":"2026-12-30","routeName":"DHDD","departureTime":"18:00:00"}""",
                        ),
                ).andExpect(status().`is`(code))
                .andExpect(jsonPath("$.message").value(message))
        }
    }
}
