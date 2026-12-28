package app.hyuabot.backend.shuttle.domain

import java.time.LocalDate

// An operating day together with the timetable in effect on it.
data class ShuttleServiceDay(
    val date: LocalDate,
    val period: String,
    val weekday: Boolean,
)
