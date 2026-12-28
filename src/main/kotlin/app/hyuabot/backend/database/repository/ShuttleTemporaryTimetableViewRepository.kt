package app.hyuabot.backend.database.repository

import app.hyuabot.backend.database.entity.ShuttleTemporaryTimetableView
import app.hyuabot.backend.database.key.ShuttleTimetableViewID
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate

interface ShuttleTemporaryTimetableViewRepository : JpaRepository<ShuttleTemporaryTimetableView, ShuttleTimetableViewID> {
    @Query("SELECT trip FROM shuttle_temporary_timetable_view trip WHERE :date BETWEEN trip.startDate AND trip.endDate")
    fun findOperatingOn(date: LocalDate): List<ShuttleTemporaryTimetableView>
}
