package app.hyuabot.backend.shuttle.domain

import io.swagger.v3.oas.annotations.media.Schema

data class ShuttleTemporaryTimetableResponse(
    @get:Schema(description = "임시 차량 ID", example = "1000000000")
    val seq: Int,
    @get:Schema(description = "운행 시작 날짜", example = "2026-12-28")
    val startDate: String,
    @get:Schema(description = "운행 종료 날짜 (포함)", example = "2026-12-28")
    val endDate: String,
    @get:Schema(description = "노선 ID", example = "DHDD")
    val routeName: String,
    @get:Schema(description = "셔틀콕 출발 시간", example = "18:00:00")
    val departureTime: String,
)
