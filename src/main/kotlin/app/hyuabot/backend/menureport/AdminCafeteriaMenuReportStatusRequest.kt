package app.hyuabot.backend.menureport

data class AdminCafeteriaMenuReportStatusRequest(
    val cafeteriaId: Int,
    val type: String,
    val food: String,
    val kind: String,
    /** none(기본: 제보 수 기준) · hidden(허위 처리) · confirmed(확인 또는 관리자 직접 등록) */
    val status: String,
)
