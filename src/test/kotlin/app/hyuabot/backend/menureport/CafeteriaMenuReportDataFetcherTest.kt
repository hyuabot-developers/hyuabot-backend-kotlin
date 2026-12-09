package app.hyuabot.backend.menureport

import app.hyuabot.backend.utility.ScalarRegistration
import com.netflix.graphql.dgs.DgsQueryExecutor
import com.netflix.graphql.dgs.test.EnableDgsTest
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@EnableDgsTest
@SpringJUnitConfig
@Import(CafeteriaMenuReportDataFetcher::class, ScalarRegistration::class)
class CafeteriaMenuReportDataFetcherTest {
    @Autowired lateinit var dgsQueryExecutor: DgsQueryExecutor

    @MockitoBean lateinit var service: CafeteriaMenuReportService

    private val installationId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")
    private val request = CafeteriaMenuReportRequest(cafeteriaId = 11, type = "중식", food = "돈까스", kind = "sold_out")
    private val report =
        CafeteriaMenuReportsResponse.MenuReport(
            cafeteriaId = 11,
            type = "중식",
            food = "돈까스",
            soldOut = CafeteriaMenuReportsResponse.KindReport(visible = true, confirmed = true, count = 2),
            changed = CafeteriaMenuReportsResponse.KindReport(visible = false, confirmed = false, count = null),
            mine = listOf("sold_out", "changed"),
        )

    private val reportFields =
        "cafeteriaId type food soldOut { visible confirmed count } changed { visible confirmed count } mine"

    private fun mutation(
        name: String,
        installation: String = installationId.toString(),
        kind: String = "SOLD_OUT",
    ) = """
        mutation {
            $name(input: { installationId: "$installation", cafeteriaId: 11, type: "중식", food: "돈까스", kind: $kind }) {
                report { $reportFields }
                error
            }
        }
        """.trimIndent()

    @Test
    @DisplayName("Today's reports come back with the KST date, states and own kinds")
    fun queryReports() {
        whenever(service.getReports(2, installationId)).thenReturn(
            CafeteriaMenuReportsResponse(LocalDate.of(2026, 12, 10), listOf(report), Instant.parse("2026-12-09T23:30:00Z")),
        )

        val result =
            dgsQueryExecutor.execute(
                """{ cafeteriaReports(input: { campus: 2, installationId: "$installationId" }) { date updatedAt reports { $reportFields } } }""",
            )

        assertTrue(result.errors.isEmpty(), result.errors.toString())
        val data = result.getData<Map<String, Map<String, Any?>>>()["cafeteriaReports"]!!
        assertEquals("2026-12-10", data["date"])
        assertEquals("2026-12-10T08:30:00+09:00", data["updatedAt"])
        val first = (data["reports"] as List<*>).single() as Map<*, *>
        assertEquals(mapOf("visible" to true, "confirmed" to true, "count" to 2), first["soldOut"])
        assertEquals(mapOf("visible" to false, "confirmed" to false, "count" to null), first["changed"])
        assertEquals(listOf("SOLD_OUT", "CHANGED"), first["mine"])
    }

    @Test
    @DisplayName("A missing or malformed installation id reads reports without own kinds")
    fun queryWithoutInstallation() {
        val empty = CafeteriaMenuReportsResponse(LocalDate.of(2026, 12, 10), emptyList(), Instant.parse("2026-12-09T23:30:00Z"))
        whenever(service.getReports(2, null)).thenReturn(empty)

        listOf("{ campus: 2 }", """{ campus: 2, installationId: "not-a-uuid" }""").forEach { input ->
            val result = dgsQueryExecutor.execute("{ cafeteriaReports(input: $input) { reports { food } } }")
            assertTrue(result.errors.isEmpty(), result.errors.toString())
        }
    }

    @Test
    @DisplayName("Report and withdraw map the enum kind and return the updated row")
    fun reportAndWithdraw() {
        whenever(service.report(installationId, request)).thenReturn(report)
        whenever(service.withdraw(installationId, request.copy(kind = "changed"))).thenReturn(report.copy(mine = emptyList()))

        val reported = dgsQueryExecutor.execute(mutation("reportCafeteriaMenu"))
        val withdrawn = dgsQueryExecutor.execute(mutation("withdrawCafeteriaMenuReport", kind = "CHANGED"))

        assertTrue(reported.errors.isEmpty(), reported.errors.toString())
        val reportedResult = reported.getData<Map<String, Map<String, Any?>>>()["reportCafeteriaMenu"]!!
        assertNull(reportedResult["error"])
        assertEquals(2, ((reportedResult["report"] as Map<*, *>)["soldOut"] as Map<*, *>)["count"])
        val withdrawnResult = withdrawn.getData<Map<String, Map<String, Any?>>>()["withdrawCafeteriaMenuReport"]!!
        assertEquals(emptyList<String>(), (withdrawnResult["report"] as Map<*, *>)["mine"])
    }

    @Test
    @DisplayName("Failures come back as an error code instead of a GraphQL error")
    fun failures() {
        whenever(service.report(installationId, request))
            .thenThrow(IllegalArgumentException())
            .thenThrow(CafeteriaMenuReportTargetNotFoundException())
            .thenThrow(CafeteriaMenuReportRateLimitedException())

        listOf("INVALID_INPUT", "MENU_NOT_FOUND", "RATE_LIMITED").forEach { expected ->
            assertEquals(expected, errorOf(mutation("reportCafeteriaMenu")))
        }
    }

    @Test
    @DisplayName("A malformed installation id is rejected before the service")
    fun malformedInstallation() {
        assertEquals("INVALID_INPUT", errorOf(mutation("reportCafeteriaMenu", installation = "not-a-uuid")))
        verify(service, never()).report(any(), any())
    }

    private fun errorOf(document: String): Any? {
        val result = dgsQueryExecutor.execute(document)
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        val payload = result.getData<Map<String, Map<String, Any?>>>()["reportCafeteriaMenu"]!!
        assertNull(payload["report"])
        return payload["error"]
    }
}
