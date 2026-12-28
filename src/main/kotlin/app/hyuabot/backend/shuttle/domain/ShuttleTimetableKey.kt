package app.hyuabot.backend.shuttle.domain

import app.hyuabot.backend.codegen.types.ShuttleLimitInput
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
    // Includes the temporary trips of this day; null leaves them out.
    val serviceDay: ShuttleServiceDay? = null,
)
