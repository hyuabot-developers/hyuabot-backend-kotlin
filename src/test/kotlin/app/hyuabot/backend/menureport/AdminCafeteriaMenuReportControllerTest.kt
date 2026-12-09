package app.hyuabot.backend.menureport

import app.hyuabot.backend.security.AdminPermission
import app.hyuabot.backend.security.WithCustomMockUser
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.time.LocalDate

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminCafeteriaMenuReportControllerTest {
    @MockitoBean
    private lateinit var service: CafeteriaMenuReportService

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    private val request =
        AdminCafeteriaMenuReportStatusRequest(cafeteriaId = 11, type = "중식", food = "돈까스", kind = "sold_out", status = "confirmed")
    private val kindReport =
        AdminCafeteriaMenuReportsResponse.KindReport(
            1,
            "confirmed",
            true,
            "cafeteria_admin",
            Instant.parse("2026-12-10T03:00:00Z"),
        )

    @Test
    @DisplayName("Cafeteria admins list today's menu rows with report state")
    @WithCustomMockUser(username = "cafeteria_admin", permissions = [AdminPermission.CAFETERIA])
    fun listReports() {
        doReturn(
            AdminCafeteriaMenuReportsResponse(
                date = LocalDate.of(2026, 12, 10),
                visibleThreshold = 2,
                menus =
                    listOf(
                        AdminCafeteriaMenuReportsResponse.Menu(
                            11,
                            "학생식당",
                            "중식",
                            "돈까스",
                            soldOut = kindReport,
                            changed = AdminCafeteriaMenuReportsResponse.KindReport(0, "none", false, null, null),
                        ),
                    ),
                updatedAt = Instant.parse("2026-12-10T03:00:00Z"),
            ),
        ).whenever(service).getAdminReports(2)

        mockMvc
            .perform(get("/api/v1/cafeteria/reports").param("campus", "2"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.visibleThreshold").value(2))
            .andExpect(jsonPath("$.menus[0].cafeteriaName").value("학생식당"))
            .andExpect(jsonPath("$.menus[0].soldOut.status").value("confirmed"))
    }

    @Test
    @DisplayName("Cafeteria admins set a moderation status as themselves")
    @WithCustomMockUser(username = "cafeteria_admin", permissions = [AdminPermission.CAFETERIA])
    fun setStatus() {
        doReturn(kindReport).whenever(service).setStatus(request, "cafeteria_admin")

        mockMvc
            .perform(
                put("/api/v1/cafeteria/reports/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("confirmed"))
            .andExpect(jsonPath("$.updatedBy").value("cafeteria_admin"))
    }

    @Test
    @DisplayName("A replaced menu row cannot be moderated")
    @WithCustomMockUser(username = "cafeteria_admin", permissions = [AdminPermission.CAFETERIA])
    fun setStatusForMissingMenu() {
        doThrow(CafeteriaMenuReportTargetNotFoundException()).whenever(service).setStatus(request, "cafeteria_admin")

        mockMvc
            .perform(
                put("/api/v1/cafeteria/reports/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)),
            ).andExpect(status().isNotFound)
            .andExpect(jsonPath("$.message").value("CAFETERIA_MENU_NOT_FOUND"))
    }

    @Test
    @DisplayName("Unsupported moderation values are rejected")
    @WithCustomMockUser(username = "cafeteria_admin", permissions = [AdminPermission.CAFETERIA])
    fun setInvalidStatus() {
        doThrow(IllegalArgumentException()).whenever(service).setStatus(request, "cafeteria_admin")

        mockMvc
            .perform(
                put("/api/v1/cafeteria/reports/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)),
            ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.message").value("INVALID_CAFETERIA_MENU_REPORT_STATUS"))
    }

    @Test
    @DisplayName("Admins without the cafeteria permission are refused")
    @WithCustomMockUser(username = "bus_admin", permissions = [AdminPermission.BUS])
    fun refusesOtherPermissions() {
        mockMvc.perform(get("/api/v1/cafeteria/reports")).andExpect(status().isForbidden)
    }

    @Test
    @DisplayName("Anonymous users cannot reach the moderation API")
    fun refusesAnonymous() {
        mockMvc.perform(get("/api/v1/cafeteria/reports")).andExpect(status().isUnauthorized)
    }
}
