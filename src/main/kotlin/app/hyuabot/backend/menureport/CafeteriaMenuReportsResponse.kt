package app.hyuabot.backend.menureport

import java.time.Instant
import java.time.LocalDate

data class CafeteriaMenuReportsResponse(
    val date: LocalDate,
    val reports: List<MenuReport>,
    val updatedAt: Instant,
) {
    data class MenuReport(
        val cafeteriaId: Int,
        val type: String,
        val food: String,
        val soldOut: KindReport,
        val changed: KindReport,
        /** 이 설치 ID가 남긴 제보 종류. 공개 전이면 앱이 '확인 대기 중'으로 보여 준다. */
        val mine: List<String>,
    )

    /**
     * 공개 여부는 서버가 정한다: 숨김이 아니고, 관리자 확인이거나 제보 수가 공개 기준 이상일 때.
     * [count]는 공개된 경우에만 담는다.
     */
    data class KindReport(
        val visible: Boolean,
        val confirmed: Boolean,
        val count: Long?,
    )
}
