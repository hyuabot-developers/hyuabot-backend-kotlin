package app.hyuabot.backend.shuttle.domain

import app.hyuabot.backend.codegen.types.ShuttleLimitInput
import java.time.LocalDate
import java.time.LocalTime

data class ShuttleTimetableKey(
    val stop: String,
    val periods: Set<String>,
    val weekdays: Set<Boolean>,
    val routes: Set<String>?,
    val tags: Set<String>?,
    val destinations: Set<String>?,
    val after: LocalTime?,
    val limit: ShuttleLimitInput,
    // Includes the temporary trips of this date. When set, periods and weekdays hold the single value in effect that day.
    val serviceDate: LocalDate? = null,
)
