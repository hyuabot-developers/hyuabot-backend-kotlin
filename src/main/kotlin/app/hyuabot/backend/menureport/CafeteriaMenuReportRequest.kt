package app.hyuabot.backend.menureport

/** 오늘 메뉴 한 행에 대한 제보. 대상은 GraphQL `cafeteria` 응답의 식당 번호·끼니·메뉴 문자열을 그대로 보낸다. */
data class CafeteriaMenuReportRequest(
    val cafeteriaId: Int,
    val type: String,
    val food: String,
    val kind: String,
)
