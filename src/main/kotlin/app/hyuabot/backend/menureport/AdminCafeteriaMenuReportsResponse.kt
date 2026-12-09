package app.hyuabot.backend.menureport

import java.time.Instant
import java.time.LocalDate

data class AdminCafeteriaMenuReportsResponse(
    val date: LocalDate,
    val visibleThreshold: Long,
    /** 오늘 메뉴 전체. 제보가 없는 행도 담아 관리자가 직접 품절을 등록할 수 있게 한다. */
    val menus: List<Menu>,
    val updatedAt: Instant,
) {
    data class Menu(
        val cafeteriaId: Int,
        val cafeteriaName: String,
        val type: String,
        val food: String,
        val soldOut: KindReport,
        val changed: KindReport,
    )

    data class KindReport(
        val count: Long,
        /** none · hidden · confirmed */
        val status: String,
        val visible: Boolean,
        val updatedBy: String?,
        val updatedAt: Instant?,
    )
}
