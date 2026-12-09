package app.hyuabot.backend.menureport

import app.hyuabot.backend.codegen.types.CafeteriaMenuReport
import app.hyuabot.backend.codegen.types.CafeteriaMenuReportError
import app.hyuabot.backend.codegen.types.CafeteriaMenuReportInput
import app.hyuabot.backend.codegen.types.CafeteriaMenuReportKind
import app.hyuabot.backend.codegen.types.CafeteriaMenuReportResult
import app.hyuabot.backend.codegen.types.CafeteriaMenuReportState
import app.hyuabot.backend.codegen.types.CafeteriaReports
import app.hyuabot.backend.codegen.types.CafeteriaReportsInput
import app.hyuabot.backend.utility.LocalDateTimeBuilder
import com.netflix.graphql.dgs.DgsComponent
import com.netflix.graphql.dgs.DgsMutation
import com.netflix.graphql.dgs.DgsQuery
import com.netflix.graphql.dgs.InputArgument
import java.util.UUID

/** 앱이 쓰는 학식 제보 GraphQL. 관리자 기능은 REST(`/api/v1/cafeteria/reports`)에 있다. */
@DgsComponent
class CafeteriaMenuReportDataFetcher(
    private val cafeteriaMenuReportService: CafeteriaMenuReportService,
) {
    @DgsQuery
    fun cafeteriaReports(
        @InputArgument input: CafeteriaReportsInput,
    ): CafeteriaReports {
        val response = cafeteriaMenuReportService.getReports(input.campus, input.installationId?.let(::parseUuid))
        return CafeteriaReports(
            date = response.date,
            updatedAt = response.updatedAt.atZone(LocalDateTimeBuilder.serviceTimezone),
            reports = response.reports.map(::toGraphQL),
        )
    }

    @DgsMutation
    fun reportCafeteriaMenu(
        @InputArgument input: CafeteriaMenuReportInput,
    ): CafeteriaMenuReportResult = mutate(input) { id, request -> cafeteriaMenuReportService.report(id, request) }

    @DgsMutation
    fun withdrawCafeteriaMenuReport(
        @InputArgument input: CafeteriaMenuReportInput,
    ): CafeteriaMenuReportResult = mutate(input) { id, request -> cafeteriaMenuReportService.withdraw(id, request) }

    private fun mutate(
        input: CafeteriaMenuReportInput,
        action: (UUID, CafeteriaMenuReportRequest) -> CafeteriaMenuReportsResponse.MenuReport,
    ): CafeteriaMenuReportResult {
        val installationId = parseUuid(input.installationId) ?: return failure(CafeteriaMenuReportError.INVALID_INPUT)
        val request =
            CafeteriaMenuReportRequest(
                cafeteriaId = input.cafeteriaId,
                type = input.type,
                food = input.food,
                kind = input.kind.name.lowercase(),
            )
        return try {
            CafeteriaMenuReportResult(report = toGraphQL(action(installationId, request)))
        } catch (_: IllegalArgumentException) {
            failure(CafeteriaMenuReportError.INVALID_INPUT)
        } catch (_: CafeteriaMenuReportTargetNotFoundException) {
            failure(CafeteriaMenuReportError.MENU_NOT_FOUND)
        } catch (_: CafeteriaMenuReportRateLimitedException) {
            failure(CafeteriaMenuReportError.RATE_LIMITED)
        }
    }

    private fun failure(error: CafeteriaMenuReportError) = CafeteriaMenuReportResult(error = error)

    private fun parseUuid(value: String): UUID? = runCatching { UUID.fromString(value) }.getOrNull()

    private fun toGraphQL(report: CafeteriaMenuReportsResponse.MenuReport) =
        CafeteriaMenuReport(
            cafeteriaId = report.cafeteriaId,
            type = report.type,
            food = report.food,
            soldOut = toGraphQL(report.soldOut),
            changed = toGraphQL(report.changed),
            mine = report.mine.map { CafeteriaMenuReportKind.valueOf(it.uppercase()) },
        )

    private fun toGraphQL(state: CafeteriaMenuReportsResponse.KindReport) =
        CafeteriaMenuReportState(
            visible = state.visible,
            confirmed = state.confirmed,
            count = state.count?.toInt(),
        )
}
