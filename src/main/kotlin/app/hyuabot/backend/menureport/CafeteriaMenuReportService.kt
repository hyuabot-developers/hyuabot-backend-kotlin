package app.hyuabot.backend.menureport

import app.hyuabot.backend.cafeteria.CafeteriaService
import app.hyuabot.backend.cafeteria.MenuService
import app.hyuabot.backend.utility.LocalDateTimeBuilder
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.scripting.support.ResourceScriptSource
import org.springframework.stereotype.Service
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * 오늘 학식 메뉴 행에 대한 익명 제보(품절 · 메뉴 변경)와 관리자 검토.
 *
 * - 제보와 검토 상태는 Redis에만 두고 KST 기준 다음 날 01시에 만료된다.
 * - 대상은 (식당, 날짜, 끼니, 메뉴 문자열)로 식별한다. 메뉴 updater가 행을 지우고 다시 넣어 `seq`가 바뀌기 때문이다.
 *   조회는 지금 메뉴에 있는 행만 돌려주므로, 갱신으로 메뉴 문자열이 바뀌면 이전 메뉴의 제보와 검토 상태는 더 이상 보이지 않는다.
 * - 공개 조건: 숨김이 아니고, 관리자 확인이거나 서로 다른 설치 ID의 제보가 [visibleThreshold] 이상.
 */
@Service
class CafeteriaMenuReportService(
    private val redisTemplate: RedisTemplate<String, String>,
    private val meterRegistry: MeterRegistry,
    private val watchAnalyticsClock: Clock,
    private val cafeteriaService: CafeteriaService,
    private val menuService: MenuService,
    @param:Value("\${hyuabot.cafeteria-report.visible-threshold:2}")
    private val visibleThreshold: Long,
) {
    private val addScript = script("scripts/cafeteria-menu-report-add.lua")
    private val removeScript = script("scripts/cafeteria-menu-report-remove.lua")

    fun getReports(
        campus: Int,
        installationId: UUID?,
    ): CafeteriaMenuReportsResponse {
        val now = Instant.now(watchAnalyticsClock)
        val today = serviceDate(now)
        val state = readState(today, installationId)
        if (state.isEmpty()) return CafeteriaMenuReportsResponse(today, emptyList(), now)

        val reports =
            cafeteriaService.getCafeteriaList(campusID = campus).flatMap { cafeteria ->
                menuService.getMenuViewByDate(cafeteriaID = cafeteria.id, date = today).mapNotNull { menu ->
                    state
                        .publicReport(cafeteria.id, menu.type, menu.food)
                        .takeIf { it.soldOut.visible || it.changed.visible || it.mine.isNotEmpty() }
                }
            }
        return CafeteriaMenuReportsResponse(today, reports, now)
    }

    fun report(
        installationId: UUID,
        request: CafeteriaMenuReportRequest,
    ): CafeteriaMenuReportsResponse.MenuReport = mutate(installationId, request, add = true)

    fun withdraw(
        installationId: UUID,
        request: CafeteriaMenuReportRequest,
    ): CafeteriaMenuReportsResponse.MenuReport = mutate(installationId, request, add = false)

    fun getAdminReports(campus: Int?): AdminCafeteriaMenuReportsResponse {
        val now = Instant.now(watchAnalyticsClock)
        val today = serviceDate(now)
        val state = readState(today, null)
        val menus =
            cafeteriaService.getCafeteriaList(campusID = campus).flatMap { cafeteria ->
                menuService.getMenuViewByDate(cafeteriaID = cafeteria.id, date = today).map { menu ->
                    val target = targetHash(cafeteria.id, menu.type, menu.food)
                    AdminCafeteriaMenuReportsResponse.Menu(
                        cafeteriaId = cafeteria.id,
                        cafeteriaName = cafeteria.name,
                        type = menu.type,
                        food = menu.food,
                        soldOut = state.adminKind(target, Kind.SOLD_OUT),
                        changed = state.adminKind(target, Kind.CHANGED),
                    )
                }
            }
        return AdminCafeteriaMenuReportsResponse(today, visibleThreshold, menus, now)
    }

    fun setStatus(
        request: AdminCafeteriaMenuReportStatusRequest,
        adminUserId: String,
    ): AdminCafeteriaMenuReportsResponse.KindReport {
        val kind = Kind.from(request.kind)
        val status = Status.from(request.status)
        val now = Instant.now(watchAnalyticsClock)
        val today = serviceDate(now)
        requireTodayMenu(request.cafeteriaId, request.type, request.food, today)

        val target = targetHash(request.cafeteriaId, request.type, request.food)
        val key = moderationKey(today)
        if (status == Status.NONE) {
            redisTemplate.opsForHash<String, String>().delete(key, field(target, kind))
        } else {
            redisTemplate
                .opsForHash<String, String>()
                .put(key, field(target, kind), Moderation(status, adminUserId, now).encode())
            redisTemplate.expireAt(key, expiresAt(today))
        }
        meterRegistry
            .counter(
                "hyuabot.cafeteria.menu.report.moderations",
                "kind",
                kind.value,
                "status",
                status.value,
            ).increment()
        return readState(today, null).adminKind(target, kind)
    }

    private fun mutate(
        installationId: UUID,
        request: CafeteriaMenuReportRequest,
        add: Boolean,
    ): CafeteriaMenuReportsResponse.MenuReport {
        val kind = Kind.from(request.kind)
        val now = Instant.now(watchAnalyticsClock)
        val today = serviceDate(now)
        requireTodayMenu(request.cafeteriaId, request.type, request.food, today)

        val target = targetHash(request.cafeteriaId, request.type, request.food)
        val keys =
            listOf(
                membersKey(today, target, kind),
                countsKey(today),
                installationKey(today, installationId),
                rateKey(installationId),
            )
        val result =
            if (add) {
                redisTemplate.execute(
                    addScript,
                    keys,
                    installationId.toString(),
                    field(target, kind),
                    expiresAt(today).epochSecond.toString(),
                    MIN_REPORT_INTERVAL_SECONDS.toString(),
                    DAILY_REPORT_LIMIT.toString(),
                )
            } else {
                redisTemplate.execute(removeScript, keys, installationId.toString(), field(target, kind))
            } ?: 0L
        if (result < 0) throw CafeteriaMenuReportRateLimitedException()

        meterRegistry
            .counter(
                "hyuabot.cafeteria.menu.reports",
                "action",
                if (add) "report" else "withdraw",
                "kind",
                kind.value,
                "cafeteria_id",
                request.cafeteriaId.toString(),
            ).increment()
        return readState(today, installationId).publicReport(request.cafeteriaId, request.type, request.food)
    }

    private fun requireTodayMenu(
        cafeteriaId: Int,
        type: String,
        food: String,
        today: LocalDate,
    ) {
        require(type.isNotBlank() && food.isNotBlank())
        val exists =
            menuService
                .getMenuViewByDate(cafeteriaID = cafeteriaId, date = today)
                .any { it.type == type && it.food == food }
        if (!exists) throw CafeteriaMenuReportTargetNotFoundException()
    }

    private fun readState(
        today: LocalDate,
        installationId: UUID?,
    ): ReportState {
        val hashOps = redisTemplate.opsForHash<String, String>()
        return ReportState(
            counts = hashOps.entries(countsKey(today)),
            moderation = hashOps.entries(moderationKey(today)).mapValues { Moderation.decode(it.value) },
            mine = installationId?.let { redisTemplate.opsForSet().members(installationKey(today, it)) }.orEmpty(),
        )
    }

    private inner class ReportState(
        private val counts: Map<String, String>,
        private val moderation: Map<String, Moderation?>,
        private val mine: Set<String>,
    ) {
        fun isEmpty() = counts.isEmpty() && moderation.isEmpty() && mine.isEmpty()

        fun count(
            target: String,
            kind: Kind,
        ) = counts[field(target, kind)]?.toLongOrNull()?.coerceAtLeast(0) ?: 0L

        fun status(
            target: String,
            kind: Kind,
        ) = moderation[field(target, kind)]?.status ?: Status.NONE

        fun visible(
            target: String,
            kind: Kind,
        ): Boolean =
            when (status(target, kind)) {
                Status.HIDDEN -> false
                Status.CONFIRMED -> true
                Status.NONE -> count(target, kind) >= visibleThreshold
            }

        fun publicReport(
            cafeteriaId: Int,
            type: String,
            food: String,
        ): CafeteriaMenuReportsResponse.MenuReport {
            val target = targetHash(cafeteriaId, type, food)
            return CafeteriaMenuReportsResponse.MenuReport(
                cafeteriaId = cafeteriaId,
                type = type,
                food = food,
                soldOut = publicKind(target, Kind.SOLD_OUT),
                changed = publicKind(target, Kind.CHANGED),
                mine = Kind.entries.filter { field(target, it) in mine }.map { it.value },
            )
        }

        private fun publicKind(
            target: String,
            kind: Kind,
        ): CafeteriaMenuReportsResponse.KindReport {
            val visible = visible(target, kind)
            return CafeteriaMenuReportsResponse.KindReport(
                visible = visible,
                confirmed = visible && status(target, kind) == Status.CONFIRMED,
                count = count(target, kind).takeIf { visible },
            )
        }

        fun adminKind(
            target: String,
            kind: Kind,
        ): AdminCafeteriaMenuReportsResponse.KindReport {
            val moderation = moderation[field(target, kind)]
            return AdminCafeteriaMenuReportsResponse.KindReport(
                count = count(target, kind),
                status = (moderation?.status ?: Status.NONE).value,
                visible = visible(target, kind),
                updatedBy = moderation?.adminUserId,
                updatedAt = moderation?.updatedAt,
            )
        }
    }

    private fun serviceDate(now: Instant): LocalDate = now.atZone(LocalDateTimeBuilder.serviceTimezone).toLocalDate()

    private fun expiresAt(date: LocalDate): Instant =
        date
            .plusDays(1)
            .atStartOfDay(LocalDateTimeBuilder.serviceTimezone)
            .toInstant()
            .plus(EXPIRY_GRACE)

    internal enum class Kind(
        val value: String,
    ) {
        SOLD_OUT("sold_out"),
        CHANGED("changed"),
        ;

        companion object {
            fun from(value: String) = entries.firstOrNull { it.value == value } ?: throw IllegalArgumentException()
        }
    }

    internal enum class Status(
        val value: String,
    ) {
        NONE("none"),
        HIDDEN("hidden"),
        CONFIRMED("confirmed"),
        ;

        companion object {
            fun from(value: String) = entries.firstOrNull { it.value == value } ?: throw IllegalArgumentException()
        }
    }

    /** 검토 상태 값: `status\tadminUserId\tepochSeconds`. */
    internal data class Moderation(
        val status: Status,
        val adminUserId: String,
        val updatedAt: Instant,
    ) {
        fun encode() = "${status.value}\t$adminUserId\t${updatedAt.epochSecond}"

        companion object {
            fun decode(value: String): Moderation? {
                val parts = value.split('\t')
                if (parts.size != 3) return null
                val status = Status.entries.firstOrNull { it.value == parts[0] } ?: return null
                val epoch = parts[2].toLongOrNull() ?: return null
                return Moderation(status, parts[1], Instant.ofEpochSecond(epoch))
            }
        }
    }

    companion object {
        private const val KEY_PREFIX = "cafeteria:report"
        private const val MIN_REPORT_INTERVAL_SECONDS = 1L
        private const val DAILY_REPORT_LIMIT = 20L
        private val EXPIRY_GRACE: Duration = Duration.ofHours(1)

        private fun script(path: String) =
            DefaultRedisScript<Long>().apply {
                setScriptSource(ResourceScriptSource(ClassPathResource(path)))
                resultType = Long::class.java
            }

        /** 대상 식별자. 클라이언트는 이 값을 계산하지 않고 원래 필드를 보낸다. */
        internal fun targetHash(
            cafeteriaId: Int,
            type: String,
            food: String,
        ): String =
            MessageDigest
                .getInstance("SHA-256")
                .digest("$cafeteriaId\n$type\n$food".toByteArray(Charsets.UTF_8))
                .take(8)
                .joinToString("") { "%02x".format(it) }

        private fun field(
            target: String,
            kind: Kind,
        ) = "$target:${kind.value}"

        internal fun countsKey(date: LocalDate) = "$KEY_PREFIX:$date:counts"

        internal fun moderationKey(date: LocalDate) = "$KEY_PREFIX:$date:moderation"

        internal fun membersKey(
            date: LocalDate,
            target: String,
            kind: Kind,
        ) = "$KEY_PREFIX:$date:$target:${kind.value}"

        internal fun installationKey(
            date: LocalDate,
            installationId: UUID,
        ) = "$KEY_PREFIX:$date:installation:$installationId"

        internal fun rateKey(installationId: UUID) = "$KEY_PREFIX:rate:$installationId"
    }
}
