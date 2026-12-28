package app.hyuabot.backend.shuttle.service

import app.hyuabot.backend.database.entity.ShuttleTemporaryTimetable
import app.hyuabot.backend.database.repository.ShuttleRouteRepository
import app.hyuabot.backend.database.repository.ShuttleRouteStopRepository
import app.hyuabot.backend.database.repository.ShuttleTemporaryTimetableRepository
import app.hyuabot.backend.shuttle.domain.ShuttleTemporaryTimetableRequest
import app.hyuabot.backend.shuttle.exception.DuplicateShuttleTemporaryTimetableException
import app.hyuabot.backend.shuttle.exception.InvalidShuttleTemporaryTimetableException
import app.hyuabot.backend.shuttle.exception.ShuttleRouteNotFoundException
import app.hyuabot.backend.shuttle.exception.ShuttleTemporaryTimetableNotFoundException
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException

@Service
class ShuttleTemporaryTimetableService(
    private val temporaryTimetableRepository: ShuttleTemporaryTimetableRepository,
    private val routeRepository: ShuttleRouteRepository,
    private val routeStopRepository: ShuttleRouteStopRepository,
) {
    private data class Trip(
        val routeName: String,
        val startDate: LocalDate,
        val endDate: LocalDate,
        val shuttlecockTime: LocalTime,
    )

    fun getAll(): List<ShuttleTemporaryTimetable> =
        temporaryTimetableRepository.findAll().sortedWith(compareBy({ it.startDate }, { it.shuttlecockTime }, { it.routeName }))

    fun get(seq: Int): ShuttleTemporaryTimetable =
        temporaryTimetableRepository.findById(seq).orElseThrow { ShuttleTemporaryTimetableNotFoundException() }

    fun create(request: ShuttleTemporaryTimetableRequest): ShuttleTemporaryTimetable {
        val trip = validate(request, seq = null)
        return temporaryTimetableRepository.save(
            ShuttleTemporaryTimetable(
                routeName = trip.routeName,
                startDate = trip.startDate,
                endDate = trip.endDate,
                shuttlecockTime = trip.shuttlecockTime,
            ),
        )
    }

    fun update(
        seq: Int,
        request: ShuttleTemporaryTimetableRequest,
    ): ShuttleTemporaryTimetable {
        val existing = get(seq)
        val trip = validate(request, seq)
        return temporaryTimetableRepository.save(
            existing.apply {
                routeName = trip.routeName
                startDate = trip.startDate
                endDate = trip.endDate
                shuttlecockTime = trip.shuttlecockTime
            },
        )
    }

    fun delete(seq: Int) = temporaryTimetableRepository.delete(get(seq))

    private fun validate(
        request: ShuttleTemporaryTimetableRequest,
        seq: Int?,
    ): Trip {
        val trip =
            Trip(
                routeName = request.routeName,
                startDate = parse("LOCAL_DATE_NOT_VALID") { LocalDate.parse(request.startDate) },
                endDate = parse("LOCAL_DATE_NOT_VALID") { LocalDate.parse(request.endDate) },
                shuttlecockTime = parse("LOCAL_TIME_NOT_VALID") { LocalTime.parse(request.departureTime) },
            )
        if (trip.startDate.isAfter(trip.endDate)) {
            throw InvalidShuttleTemporaryTimetableException("INVALID_DATE_RANGE")
        }
        if (!routeRepository.existsById(trip.routeName)) {
            throw ShuttleRouteNotFoundException()
        }
        // Every stop time is derived from the shuttlecock departure, so the route has to serve that stop.
        routeStopRepository.findByRouteNameAndStopName(trip.routeName, SHUTTLECOCK_STOP)
            ?: throw InvalidShuttleTemporaryTimetableException("SHUTTLECOCK_STOP_NOT_IN_ROUTE")
        val overlapping =
            temporaryTimetableRepository.findOverlapping(
                routeName = trip.routeName,
                shuttlecockTime = trip.shuttlecockTime,
                startDate = trip.startDate,
                endDate = trip.endDate,
            )
        if (overlapping.any { it.seq != seq }) {
            throw DuplicateShuttleTemporaryTimetableException()
        }
        return trip
    }

    private fun <T> parse(
        errorCode: String,
        block: () -> T,
    ): T =
        try {
            block()
        } catch (_: DateTimeParseException) {
            throw InvalidShuttleTemporaryTimetableException(errorCode)
        }

    companion object {
        private const val SHUTTLECOCK_STOP = "shuttlecock_o"
    }
}
