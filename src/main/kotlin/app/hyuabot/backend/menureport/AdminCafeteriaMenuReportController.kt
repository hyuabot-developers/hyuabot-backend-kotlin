package app.hyuabot.backend.menureport

import app.hyuabot.backend.utility.ResponseBuilder
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 학식 제보 관리. `/api/v1/cafeteria/` 아래라 CAFETERIA 권한이 필요하다. */
@RestController
@RequestMapping("/api/v1/cafeteria/reports")
class AdminCafeteriaMenuReportController(
    private val cafeteriaMenuReportService: CafeteriaMenuReportService,
) {
    @GetMapping
    fun getReports(
        @RequestParam(required = false) campus: Int?,
    ): ResponseEntity<AdminCafeteriaMenuReportsResponse> = ResponseEntity.ok(cafeteriaMenuReportService.getAdminReports(campus))

    @PutMapping("/status")
    fun setStatus(
        @RequestBody request: AdminCafeteriaMenuReportStatusRequest,
    ): ResponseEntity<*> =
        try {
            ResponseEntity.ok(cafeteriaMenuReportService.setStatus(request, currentAdminUserId()))
        } catch (_: IllegalArgumentException) {
            ResponseBuilder.response(HttpStatus.BAD_REQUEST, ResponseBuilder.Message("INVALID_CAFETERIA_MENU_REPORT_STATUS"))
        } catch (_: CafeteriaMenuReportTargetNotFoundException) {
            ResponseBuilder.response(HttpStatus.NOT_FOUND, ResponseBuilder.Message("CAFETERIA_MENU_NOT_FOUND"))
        }

    private fun currentAdminUserId(): String = SecurityContextHolder.getContext().authentication!!.name
}
