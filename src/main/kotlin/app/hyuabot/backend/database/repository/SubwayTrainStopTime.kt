package app.hyuabot.backend.database.repository

import java.time.LocalTime

/** One train's scheduled time at one station, read without loading the timetable entity and its stations. */
class SubwayTrainStopTime(
    val stationID: String,
    val trainNumber: String?,
    val departureTime: LocalTime,
)
