package app.hyuabot.backend.menureport

import app.hyuabot.backend.cafeteria.CafeteriaService
import app.hyuabot.backend.cafeteria.MenuService
import app.hyuabot.backend.codegen.types.Menu
import app.hyuabot.backend.database.entity.Cafeteria
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.data.redis.core.HashOperations
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.SetOperations
import org.springframework.data.redis.core.script.RedisScript
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import app.hyuabot.backend.menureport.CafeteriaMenuReportsResponse.KindReport as PublicKind

class CafeteriaMenuReportServiceTest {
    // 2026-12-09 23:30 UTC = 2026-12-10 08:30 KST: 서비스 날짜는 KST로 정해야 한다.
    private val now = Instant.parse("2026-12-09T23:30:00Z")
    private val today = LocalDate.of(2026, 12, 10)
    private val installationId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")
    private val redisTemplate = mock<RedisTemplate<String, String>>()
    private val hashOps = mock<HashOperations<String, String, String>>()
    private val setOps = mock<SetOperations<String, String>>()
    private val meterRegistry = SimpleMeterRegistry()
    private val cafeteriaService = mock<CafeteriaService>()
    private val menuService = mock<MenuService>()
    private val service =
        CafeteriaMenuReportService(
            redisTemplate,
            meterRegistry,
            Clock.fixed(now, ZoneOffset.UTC),
            cafeteriaService,
            menuService,
            visibleThreshold = 2,
        )
    private val lunch = Menu(seq = 1, type = "중식", food = "돈까스, 미소국", price = "6000")
    private val dinner = Menu(seq = 2, type = "석식", food = "제육볶음", price = "6000")
    private val lunchHash = CafeteriaMenuReportService.targetHash(11, "중식", "돈까스, 미소국")
    private val dinnerHash = CafeteriaMenuReportService.targetHash(11, "석식", "제육볶음")
    private val hidden = PublicKind(visible = false, confirmed = false, count = null)

    init {
        whenever(redisTemplate.opsForHash<String, String>()).thenReturn(hashOps)
        whenever(redisTemplate.opsForSet()).thenReturn(setOps)
        whenever(cafeteriaService.getCafeteriaList(anyOrNull(), anyOrNull())).thenReturn(listOf(cafeteria(11)))
        whenever(menuService.getMenuViewByDate(cafeteriaID = 11, date = today)).thenReturn(listOf(lunch, dinner))
    }

    @Test
    fun `publishes a kind only from the threshold and keeps counts private below it`() {
        stubCounts("$lunchHash:sold_out" to "2", "$lunchHash:changed" to "1", "$dinnerHash:sold_out" to "1")

        val response = service.getReports(2, null)

        assertEquals(today, response.date)
        assertEquals(now, response.updatedAt)
        assertEquals(
            listOf(
                CafeteriaMenuReportsResponse.MenuReport(
                    11,
                    "중식",
                    "돈까스, 미소국",
                    soldOut = PublicKind(visible = true, confirmed = false, count = 2),
                    changed = hidden,
                    mine = emptyList(),
                ),
            ),
            response.reports,
        )
    }

    @Test
    fun `shows the reporter their own pending report and drops rows no longer on the menu`() {
        val staleHash = CafeteriaMenuReportService.targetHash(11, "석식", "예전 메뉴")
        stubCounts("$dinnerHash:changed" to "1", "$staleHash:sold_out" to "5")
        whenever(setOps.members(CafeteriaMenuReportService.installationKey(today, installationId)))
            .thenReturn(setOf("$dinnerHash:changed"))

        val response = service.getReports(2, installationId)

        assertEquals(
            listOf(CafeteriaMenuReportsResponse.MenuReport(11, "석식", "제육볶음", hidden, hidden, listOf("changed"))),
            response.reports,
        )
    }

    @Test
    fun `hidden reports stay private and confirmed ones are public without reports`() {
        stubCounts("$lunchHash:sold_out" to "4")
        stubModeration(
            "$lunchHash:sold_out" to "hidden\tadmin\t${now.epochSecond}",
            "$dinnerHash:sold_out" to "confirmed\tadmin\t${now.epochSecond}",
        )

        val response = service.getReports(2, null)

        assertEquals(
            listOf(
                CafeteriaMenuReportsResponse.MenuReport(
                    11,
                    "석식",
                    "제육볶음",
                    soldOut = PublicKind(visible = true, confirmed = true, count = 0),
                    changed = hidden,
                    mine = emptyList(),
                ),
            ),
            response.reports,
        )
    }

    @Test
    fun `skips the menu lookup when there is nothing for today`() {
        val response = service.getReports(2, null)

        assertTrue(response.reports.isEmpty())
        verify(cafeteriaService, never()).getCafeteriaList(anyOrNull(), anyOrNull())
    }

    @Test
    fun `records a report through the script with server derived keys`() {
        whenever(
            redisTemplate.execute(any<RedisScript<Long>>(), any<List<String>>(), any(), any(), any(), any(), any()),
        ).thenReturn(1L)
        stubCounts("$dinnerHash:sold_out" to "1")
        whenever(setOps.members(CafeteriaMenuReportService.installationKey(today, installationId)))
            .thenReturn(setOf("$dinnerHash:sold_out"))

        val response = service.report(installationId, request(type = "석식", food = "제육볶음"))

        assertEquals(CafeteriaMenuReportsResponse.MenuReport(11, "석식", "제육볶음", hidden, hidden, listOf("sold_out")), response)
        val keys = argumentCaptor<List<String>>()
        // 만료는 KST 기준 다음 날 01:00 = 2026-12-10T16:00:00Z.
        verify(redisTemplate).execute(
            any<RedisScript<Long>>(),
            keys.capture(),
            eq(installationId.toString()),
            eq("$dinnerHash:sold_out"),
            eq(Instant.parse("2026-12-10T16:00:00Z").epochSecond.toString()),
            eq("1"),
            eq("20"),
        )
        assertEquals(
            listOf(
                "cafeteria:report:2026-12-10:$dinnerHash:sold_out",
                "cafeteria:report:2026-12-10:counts",
                "cafeteria:report:2026-12-10:installation:$installationId",
                "cafeteria:report:rate:$installationId",
            ),
            keys.firstValue,
        )
        assertEquals(
            1.0,
            meterRegistry
                .counter("hyuabot.cafeteria.menu.reports", "action", "report", "kind", "sold_out", "cafeteria_id", "11")
                .count(),
        )
    }

    @Test
    fun `withdraws a report through the remove script`() {
        whenever(redisTemplate.execute(any<RedisScript<Long>>(), any<List<String>>(), any(), any())).thenReturn(0L)

        val response = service.withdraw(installationId, request(kind = "changed"))

        assertEquals(CafeteriaMenuReportsResponse.MenuReport(11, "중식", "돈까스, 미소국", hidden, hidden, emptyList()), response)
        verify(
            redisTemplate,
        ).execute(any<RedisScript<Long>>(), any<List<String>>(), eq(installationId.toString()), eq("$lunchHash:changed"))
    }

    @Test
    fun `rejects rows that are not on today's menu, such as a replaced menu`() {
        assertThrows<CafeteriaMenuReportTargetNotFoundException> {
            service.report(installationId, request(food = "예전 메뉴"))
        }
        assertThrows<CafeteriaMenuReportTargetNotFoundException> {
            service.setStatus(statusRequest(food = "예전 메뉴"), "admin")
        }
        verify(redisTemplate, never()).execute(any<RedisScript<Long>>(), any<List<String>>(), any(), any(), any(), any(), any())
    }

    @Test
    fun `surfaces rate limits from the script`() {
        whenever(
            redisTemplate.execute(any<RedisScript<Long>>(), any<List<String>>(), any(), any(), any(), any(), any()),
        ).thenReturn(-1L)

        assertThrows<CafeteriaMenuReportRateLimitedException> {
            service.report(installationId, request())
        }
    }

    @Test
    fun `rejects unsupported values before touching redis`() {
        assertThrows<IllegalArgumentException> { service.report(installationId, request(kind = "delicious")) }
        assertThrows<IllegalArgumentException> { service.report(installationId, request(food = " ")) }
        assertThrows<IllegalArgumentException> { service.setStatus(statusRequest(status = "deleted"), "admin") }
        verify(menuService, never()).getMenuViewByDate(any(), any())
    }

    @Test
    fun `lists every menu row for admins with counts and moderation`() {
        stubCounts("$lunchHash:sold_out" to "1")
        stubModeration("$dinnerHash:changed" to "hidden\tadmin-1\t${now.epochSecond}")

        val response = service.getAdminReports(null)

        assertEquals(2, response.visibleThreshold)
        assertEquals(listOf("중식", "석식"), response.menus.map { it.type })
        assertEquals("학생식당", response.menus.first().cafeteriaName)
        assertEquals(AdminCafeteriaMenuReportsResponse.KindReport(1, "none", false, null, null), response.menus[0].soldOut)
        assertEquals(AdminCafeteriaMenuReportsResponse.KindReport(0, "hidden", false, "admin-1", now), response.menus[1].changed)
    }

    @Test
    fun `stores and clears moderation with the admin and expiry`() {
        service.setStatus(statusRequest(status = "confirmed"), "admin-1")
        verify(hashOps).put(
            CafeteriaMenuReportService.moderationKey(today),
            "$lunchHash:sold_out",
            "confirmed\tadmin-1\t${now.epochSecond}",
        )
        verify(redisTemplate).expireAt(CafeteriaMenuReportService.moderationKey(today), Instant.parse("2026-12-10T16:00:00Z"))

        service.setStatus(statusRequest(status = "none"), "admin-1")
        verify(hashOps).delete(CafeteriaMenuReportService.moderationKey(today), "$lunchHash:sold_out")
    }

    @Test
    fun `lists a row whose only public kind is a menu change`() {
        stubCounts("$lunchHash:changed" to "3")

        val report = service.getReports(2, null).reports.single()

        assertEquals(hidden, report.soldOut)
        assertEquals(PublicKind(visible = true, confirmed = false, count = 3), report.changed)
    }

    @Test
    fun `reads the menu when only moderation or only own reports exist`() {
        stubModeration("$lunchHash:sold_out" to "confirmed\tadmin\t${now.epochSecond}")
        assertEquals(1, service.getReports(2, null).reports.size)

        stubModeration()
        whenever(setOps.members(CafeteriaMenuReportService.installationKey(today, installationId)))
            .thenReturn(setOf("$lunchHash:sold_out"))
        assertEquals(
            listOf("sold_out"),
            service
                .getReports(2, installationId)
                .reports
                .single()
                .mine,
        )
    }

    @Test
    fun `treats a missing script result as no reports`() {
        whenever(
            redisTemplate.execute(any<RedisScript<Long>>(), any<List<String>>(), any(), any(), any(), any(), any()),
        ).thenReturn(null)

        val response = service.report(installationId, request())

        assertEquals(hidden, response.soldOut)
    }

    @Test
    fun `rejects a blank meal type`() {
        assertThrows<IllegalArgumentException> { service.report(installationId, request(type = " ")) }
    }

    @Test
    fun `ignores malformed moderation values`() {
        assertNull(CafeteriaMenuReportService.Moderation.decode("confirmed"))
        assertNull(CafeteriaMenuReportService.Moderation.decode("unknown\ta\t1"))
        assertNull(CafeteriaMenuReportService.Moderation.decode("hidden\ta\tlater"))
        assertEquals(
            CafeteriaMenuReportService.Moderation(CafeteriaMenuReportService.Status.HIDDEN, "a", Instant.ofEpochSecond(1)),
            CafeteriaMenuReportService.Moderation.decode("hidden\ta\t1"),
        )
    }

    @Test
    fun `derives a stable target hash from the raw fields`() {
        assertEquals(16, lunchHash.length)
        assertEquals(lunchHash, CafeteriaMenuReportService.targetHash(11, "중식", "돈까스, 미소국"))
        assertTrue(lunchHash != CafeteriaMenuReportService.targetHash(12, "중식", "돈까스, 미소국"))
    }

    private fun stubCounts(vararg entries: Pair<String, String>) {
        whenever(hashOps.entries(CafeteriaMenuReportService.countsKey(today))).thenReturn(mapOf(*entries))
    }

    private fun stubModeration(vararg entries: Pair<String, String>) {
        whenever(hashOps.entries(CafeteriaMenuReportService.moderationKey(today))).thenReturn(mapOf(*entries))
    }

    private fun request(
        type: String = "중식",
        food: String = "돈까스, 미소국",
        kind: String = "sold_out",
    ) = CafeteriaMenuReportRequest(cafeteriaId = 11, type = type, food = food, kind = kind)

    private fun statusRequest(
        food: String = "돈까스, 미소국",
        status: String = "confirmed",
    ) = AdminCafeteriaMenuReportStatusRequest(cafeteriaId = 11, type = "중식", food = food, kind = "sold_out", status = status)

    private fun cafeteria(id: Int) =
        Cafeteria(
            id = id,
            campusID = 2,
            name = "학생식당",
            latitude = 37.0,
            longitude = 126.0,
            breakfastTime = null,
            lunchTime = "11:00-14:00",
            dinnerTime = null,
            campus = null,
        )
}
