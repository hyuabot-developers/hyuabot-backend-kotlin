package app.hyuabot.backend.database.repository

import app.hyuabot.backend.database.entity.ShuttleTemporaryTimetable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate
import java.time.LocalTime

interface ShuttleTemporaryTimetableRepository : JpaRepository<ShuttleTemporaryTimetable, Int> {
    @Query(
        """
        SELECT trip FROM shuttle_temporary_timetable trip
        WHERE trip.routeName = :routeName
            AND trip.shuttlecockTime = :shuttlecockTime
            AND trip.startDate <= :endDate
            AND trip.endDate >= :startDate
        """,
    )
    fun findOverlapping(
        routeName: String,
        shuttlecockTime: LocalTime,
        startDate: LocalDate,
        endDate: LocalDate,
    ): List<ShuttleTemporaryTimetable>
}
