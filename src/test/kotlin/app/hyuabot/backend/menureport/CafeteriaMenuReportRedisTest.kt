package app.hyuabot.backend.menureport

import app.hyuabot.backend.cafeteria.CafeteriaService
import app.hyuabot.backend.cafeteria.MenuService
import app.hyuabot.backend.codegen.types.Menu
import app.hyuabot.backend.database.entity.Cafeteria
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 운영과 같은 RedisTemplate 빈으로 Lua 스크립트와 hash 읽기를 함께 확인한다.
 * 목은 직렬화 설정을 보지 못하므로, hash 값 serializer가 빠지면 여기서 실패한다.
 * 컨트롤러 테스트와 같은 구성(목 서비스 포함)을 써서 Spring 테스트 컨텍스트를 새로 만들지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CafeteriaMenuReportRedisTest {
    @Suppress("unused")
    @MockitoBean
    private lateinit var mockedService: CafeteriaMenuReportService

    @Autowired
    private lateinit var redisTemplate: RedisTemplate<String, String>

    // 키는 KST 다음 날 01시에 만료되므로 지금 시각을 쓴다. 과거 날짜면 EXPIREAT가 키를 바로 지운다.
    private val now = Instant.now()
    private val today = now.atZone(ZoneId.of("Asia/Seoul")).toLocalDate()
    private val cafeteriaService = mock<CafeteriaService>()
    private val menuService = mock<MenuService>()
    private val first = UUID.randomUUID()
    private val second = UUID.randomUUID()

    private val service by lazy {
        whenever(cafeteriaService.getCafeteriaList(anyOrNull(), anyOrNull())).thenReturn(
            listOf(Cafeteria(11, 2, "학생식당", 0.0, 0.0, null, null, null, null)),
        )
        whenever(menuService.getMenuViewByDate(any(), any())).thenReturn(
            listOf(Menu(1, "중식", "돈까스", "6000"), Menu(2, "석식", "제육", "6000")),
        )
        CafeteriaMenuReportService(
            redisTemplate,
            SimpleMeterRegistry(),
            Clock.fixed(now, ZoneOffset.UTC),
            cafeteriaService,
            menuService,
            visibleThreshold = 2,
        )
    }

    @AfterEach
    fun cleanUp() {
        val keys = redisTemplate.keys("cafeteria:report:$today:*") + redisTemplate.keys("cafeteria:report:rate:*")
        if (keys.isNotEmpty()) redisTemplate.delete(keys)
    }

    @Test
    @DisplayName("Reports publish from two installations, respect moderation and can be withdrawn")
    fun reportLifecycle() {
        val lunch = CafeteriaMenuReportRequest(11, "중식", "돈까스", "sold_out")

        val pending = service.report(first, lunch)
        assertEquals(false, pending.soldOut.visible)
        assertEquals(listOf("sold_out"), pending.mine)
        assertTrue(service.getReports(2, null).reports.isEmpty())
        assertThrows<CafeteriaMenuReportRateLimitedException> {
            service.report(first, CafeteriaMenuReportRequest(11, "석식", "제육", "changed"))
        }

        service.report(second, lunch)
        assertEquals(
            2L,
            service
                .getReports(2, null)
                .reports
                .single()
                .soldOut.count,
        )

        service.setStatus(AdminCafeteriaMenuReportStatusRequest(11, "중식", "돈까스", "sold_out", "hidden"), "admin")
        assertTrue(service.getReports(2, null).reports.isEmpty())
        service.setStatus(AdminCafeteriaMenuReportStatusRequest(11, "석식", "제육", "sold_out", "confirmed"), "admin")
        assertEquals(
            "석식",
            service
                .getReports(2, null)
                .reports
                .single()
                .type,
        )

        val admin = service.getAdminReports(2)
        assertEquals("hidden", admin.menus[0].soldOut.status)
        assertEquals(2L, admin.menus[0].soldOut.count)
        assertEquals("admin", admin.menus[1].soldOut.updatedBy)

        service.setStatus(AdminCafeteriaMenuReportStatusRequest(11, "중식", "돈까스", "sold_out", "none"), "admin")
        val withdrawn = service.withdraw(first, lunch)
        assertEquals(false, withdrawn.soldOut.visible)
        assertTrue(withdrawn.mine.isEmpty())
    }
}
