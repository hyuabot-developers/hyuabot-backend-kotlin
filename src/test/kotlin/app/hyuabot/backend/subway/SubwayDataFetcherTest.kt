package app.hyuabot.backend.subway

import app.hyuabot.backend.codegen.types.SubwayArrival
import app.hyuabot.backend.codegen.types.SubwayArrivalGroup
import app.hyuabot.backend.codegen.types.SubwayOriginTerminal
import app.hyuabot.backend.database.entity.PublicHoliday
import app.hyuabot.backend.database.entity.SubwayRealtime
import app.hyuabot.backend.database.entity.SubwayRoute
import app.hyuabot.backend.database.entity.SubwayRouteStation
import app.hyuabot.backend.holiday.service.PublicHolidayService
import app.hyuabot.backend.subway.controller.SubwayDataFetcher
import app.hyuabot.backend.subway.controller.SubwayTimetableDataLoader
import app.hyuabot.backend.subway.domain.SubwayTimetableKey
import app.hyuabot.backend.subway.service.SubwayService
import app.hyuabot.backend.subway.service.SubwayStationNameService
import app.hyuabot.backend.utility.ScalarRegistration
import com.netflix.graphql.dgs.DgsQueryExecutor
import com.netflix.graphql.dgs.test.EnableDgsTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.assertNotNull
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import app.hyuabot.backend.codegen.types.SubwayRoute as SubwayRouteDto
import app.hyuabot.backend.codegen.types.SubwayStation as SubwayStationDto
import app.hyuabot.backend.codegen.types.SubwayTimetable as SubwayTimetableDto

@EnableDgsTest
@SpringJUnitConfig
@Import(SubwayDataFetcher::class, SubwayTimetableDataLoader::class, ScalarRegistration::class)
class SubwayDataFetcherTest {
    @Autowired private lateinit var dgsQueryExecutor: DgsQueryExecutor

    @MockitoBean private lateinit var subwayService: SubwayService

    @MockitoBean private lateinit var publicHolidayService: PublicHolidayService

    @MockitoBean private lateinit var subwayStationNameService: SubwayStationNameService

    @BeforeEach
    fun configureStationNameFallback() {
        whenever(subwayStationNameService.displayName(any(), anyOrNull(), any())).thenAnswer { invocation ->
            invocation.getArgument(2)
        }
        whenever(subwayStationNameService.displayNameByKoreanName(any(), anyOrNull())).thenAnswer { invocation ->
            invocation.getArgument(0)
        }
    }

    private fun createRoute(
        id: Int = 1004,
        name: String = "4호선",
    ) = SubwayRoute(
        id = id,
        name = name,
        station = mutableListOf(),
    )

    private fun createStation(
        id: String = "K449",
        routeID: Int = 1004,
        name: String = "한대앞",
        order: Int = 49,
        cumulativeTime: Duration = Duration.ofMinutes(18),
        route: SubwayRoute? = null,
    ) = SubwayRouteStation(
        id = id,
        routeID = routeID,
        name = name,
        order = order,
        cumulativeTime = cumulativeTime,
        route = route,
        stationName = null,
        realtime = mutableListOf(),
        timetable = mutableListOf(),
    )

    private fun createRealtime(
        stationID: String = "K449",
        heading: String = "up",
        order: Int = 1,
        location: String = "중앙",
        remainingStop: Int = 1,
        remainingTime: Duration = Duration.ofMinutes(2),
        terminalStationID: String = "K409",
        trainNumber: String = "K4001",
        isExpress: Boolean = false,
        isLast: Boolean = false,
        status: Int = 99,
        terminalStation: SubwayRouteStation? = null,
    ) = SubwayRealtime(
        stationID = stationID,
        heading = heading,
        order = order,
        location = location,
        remainingStop = remainingStop,
        remainingTime = remainingTime,
        terminalStationID = terminalStationID,
        trainNumber = trainNumber,
        isExpress = isExpress,
        isLast = isLast,
        status = status,
        terminalStation = terminalStation,
        station = null,
        updatedAt = ZonedDateTime.now(),
    )

    private val route = createRoute()
    private val terminalStation =
        createStation(
            id = "K409",
            name = "당고개",
            order = 1,
            route = route,
        )

    private val startStation =
        createStation(
            id = "K456",
            name = "오이도",
            order = 48,
            route = route,
        )

    private val station = createStation(route = route)

    private fun createStationView() =
        SubwayStationDto(
            stationID = station.id,
            name = station.name,
            order = station.order,
            minutes = station.cumulativeTime.toMinutes().toInt(),
            route = SubwayRouteDto(seq = route.id, name = route.name),
            realtime = emptyList(),
            timetable = emptyList(),
            arrival = emptyList(),
        )

    private fun createTimetableView() =
        SubwayTimetableDto(
            seq = 1,
            time = LocalTime.parse("09:00:00"),
            weekday = "weekdays",
            direction = "up",
            origin = SubwayOriginTerminal(stationID = startStation.id, name = startStation.name),
            terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
        )

    @Test
    fun subwayAliasesKeepIndependentDirectionsAndLanguages() {
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        whenever(subwayStationNameService.displayName(station.id, "en", station.name)).thenReturn("Hanyang Univ.")
        whenever(subwayStationNameService.displayName(station.id, "ko", station.name)).thenReturn("한대앞")
        whenever(subwayService.getArrival(any(), any(), any(), anyOrNull(), any())).thenReturn(emptyList())
        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<Map<String, List<Map<String, Any>>>>(
                """
                {
                    arrivals: subway(input: { language: "en", keys: [
                        {stationID: "K449", direction: ["up"], weekdays: ["weekdays"], limit: 1}
                    ]}) { name arrival { direction } }
                    transfer: subway(input: { language: "ko", keys: [
                        {stationID: "K449", direction: ["down"], weekdays: ["weekends"], limit: 4}
                    ]}) { name arrival { direction } }
                }
                """.trimIndent(),
                "data",
            )
        assertEquals("Hanyang Univ.", result["arrivals"]!!.single()["name"])
        assertEquals("한대앞", result["transfer"]!!.single()["name"])
        assertEquals(listOf(mapOf("direction" to "up")), result["arrivals"]!!.single()["arrival"])
        assertEquals(listOf(mapOf("direction" to "down")), result["transfer"]!!.single()["arrival"])
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 빈 키")
    fun testSubwayWithEmptyKeys() {
        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: []
                    }) {
                        stationID
                        name
                        order
                    }
                }
                """.trimIndent(),
                "data.subway",
            )
        assertNotNull(result)
        assertEquals(0, result.size)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (정상, 역 정보만)")
    fun testSubwayOnlyStationInfo() {
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        language: "en-US",
                        keys: [{
                            stationID: "K449",
                            direction: ["up"],
                            weekdays: ["weekdays"],
                            limit: 10
                        }],
                    }) {
                        stationID
                        name
                        order
                    }
                }
                """.trimIndent(),
                "data.subway",
            )
        assertNotNull(result)
        assertEquals(1, result.size)
        assertEquals("K449", result[0]["stationID"])
        assertEquals("한대앞", result[0]["name"])
        assertEquals(49, result[0]["order"])
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (정상, 역 정보 + 실시간 정보 + 시간표 + 도착 정보)")
    fun testSubwayFullInfo() {
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        whenever(subwayStationNameService.displayNameByKoreanName("중앙", "en-US")).thenReturn("Jungang")
        whenever(subwayService.getRealtimeList(station.id, directions = listOf("up", "0"))).thenReturn(
            listOf(
                createRealtime(
                    terminalStation = terminalStation,
                ),
            ),
        )
        whenever(subwayService.getTimetableViews(any())).thenReturn(
            mapOf(
                SubwayTimetableKey(station.id, listOf("up"), listOf("weekdays")) to listOf(createTimetableView()),
            ),
        )
        whenever(
            subwayService.getArrival(
                eq(station.id),
                directions = eq(listOf("up", "0")),
                weekday = eq("weekdays"),
                limit = isNull(),
                currentTime = any(),
            ),
        ).thenReturn(
            listOf(
                SubwayArrivalGroup(
                    direction = "up",
                    entries =
                        listOf(
                            SubwayArrival(
                                minutes = 2,
                                terminal =
                                    SubwayOriginTerminal(
                                        stationID = terminalStation.id,
                                        name = terminalStation.name,
                                    ),
                                isRealtime = true,
                                location = "중앙",
                                stops = 1,
                                trainNumber = "K4001",
                                isExpress = false,
                                isLast = false,
                            ),
                            SubwayArrival(
                                minutes = 25,
                                terminal =
                                    SubwayOriginTerminal(
                                        stationID = terminalStation.id,
                                        name = terminalStation.name,
                                    ),
                                isRealtime = false,
                            ),
                        ),
                ),
            ),
        )
        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        language: "en-US",
                        keys: [{
                            stationID: "K449",
                            direction: ["up"],
                            weekdays: ["weekdays"],
                            limit: 10
                        }],
                    }) {
                        stationID
                        name
                        order
                        realtime {
                            location
                            minutes
                            terminal {
                                name
                            }
                        }
                        timetable {
                            time
                            origin {
                                name
                            }
                            terminal {
                                name
                            }
                        }
                        arrival {
                            direction
                            entries {
                                minutes                            
                                location
                                terminal {
                                    name
                                }
                            }
                        }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )
        assertNotNull(result)
        assertEquals(1, result.size)
        assertEquals("K449", result[0]["stationID"])
        assertEquals("한대앞", result[0]["name"])
        assertEquals(49, result[0]["order"])
        val realtime = result[0]["realtime"] as List<*>
        assertEquals("Jungang", (realtime[0] as Map<*, *>)["location"])
        val arrival = result[0]["arrival"] as List<*>
        val arrivalEntries = ((arrival[0] as Map<*, *>)["entries"] as List<*>)
        assertEquals("Jungang", (arrivalEntries[0] as Map<*, *>)["location"])
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (빈 행선 필터링)")
    fun testSubwayEmptyDirectionFilter() {
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))

        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: [{
                            stationID: "K449",
                            direction: [],
                            weekdays: ["weekdays"],
                            limit: 10
                        }],
                    }) {
                        stationID
                        name
                        order
                        realtime {
                            location
                            minutes
                            terminal {
                                name
                            }
                        }
                        arrival {
                            direction
                            entries {
                                minutes                            
                                location
                                terminal {
                                    name
                                }
                            }
                        }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )
        assertNotNull(result)
        assertEquals(1, result.size)
        val station = result[0] as Map<*, *>
        val realtime = station["realtime"] as List<*>
        val arrival = station["arrival"] as List<*>
        assertEquals(0, realtime.size)
        assertEquals(0, arrival.size)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (빈 요일 필터링)")
    fun testSubwayEmptyWeekdayFilter() {
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))

        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: [{
                            stationID: "K449",
                            direction: ["up"],
                            weekdays: [],
                            limit: 10
                        }],
                    }) {
                        stationID
                        name
                        order
                        arrival {
                            direction
                            entries {
                                minutes                            
                                location
                                terminal {
                                    name
                                }
                            }
                        }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )
        assertNotNull(result)
        assertEquals(1, result.size)
        val station = result[0] as Map<*, *>
        val arrival = station["arrival"] as List<*>
        assertEquals(0, arrival.size)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 공휴일에 weekends로 오버라이드")
    fun testSubwayArrivalOnPublicHoliday() {
        whenever(publicHolidayService.findPublicHoliday(any())).thenReturn(
            PublicHoliday(
                seq = 1,
                date = LocalDate.now(),
                name = "임시공휴일",
                calendarType = "solar",
            ),
        )
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        whenever(
            subwayService.getArrival(
                eq(station.id),
                directions = eq(listOf("up", "0")),
                weekday = eq("weekends"),
                limit = isNull(),
                currentTime = any(),
            ),
        ).thenReturn(emptyList())

        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: [{
                            stationID: "K449",
                            direction: ["up"],
                            weekdays: ["weekdays"],
                            limit: 10
                        }],
                    }) {
                        stationID
                        arrival {
                            direction
                            entries {
                                minutes
                            }
                        }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )
        assertNotNull(result)
        assertEquals(1, result.size)
        assertEquals("K449", result[0]["stationID"])
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 공휴일 아닌 경우 weekday 그대로 사용")
    fun testSubwayArrivalOnNonHoliday() {
        whenever(publicHolidayService.findPublicHoliday(any())).thenReturn(null)
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        whenever(
            subwayService.getArrival(
                eq(station.id),
                directions = eq(listOf("up", "0")),
                weekday = eq("weekdays"),
                limit = isNull(),
                currentTime = any(),
            ),
        ).thenReturn(emptyList())

        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: [{
                            stationID: "K449",
                            direction: ["up"],
                            weekdays: ["weekdays"],
                            limit: 10
                        }],
                    }) {
                        stationID
                        arrival {
                            direction
                            entries {
                                minutes
                            }
                        }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )
        assertNotNull(result)
        assertEquals(1, result.size)
        assertEquals("K449", result[0]["stationID"])
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 토요일 요일 필터를 weekends로 정규화")
    fun testSubwayArrivalNormalizesSaturday() {
        whenever(publicHolidayService.findPublicHoliday(any())).thenReturn(null)
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        whenever(
            subwayService.getArrival(
                eq(station.id),
                directions = eq(listOf("up", "0")),
                weekday = eq("weekends"),
                limit = isNull(),
                currentTime = any(),
            ),
        ).thenReturn(
            listOf(
                SubwayArrivalGroup(
                    direction = "up",
                    entries =
                        listOf(
                            SubwayArrival(
                                minutes = 4,
                                terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                                isRealtime = true,
                                location = "고잔",
                                stops = 2,
                            ),
                        ),
                ),
            ),
        )

        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: [{
                            stationID: "K449",
                            direction: ["up"],
                            weekdays: ["saturday"],
                            limit: 10
                        }],
                    }) {
                        stationID
                        arrival {
                            direction
                            entries {
                                minutes
                                location
                            }
                        }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )

        val arrival = result[0]["arrival"] as List<*>
        val group = arrival[0] as Map<*, *>
        val entries = group["entries"] as List<*>
        val entry = entries[0] as Map<*, *>
        assertEquals(4, entry["minutes"])
        assertEquals("고잔", entry["location"])
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 숫자 행선 필터를 기존 응답 행선으로 정규화")
    fun testSubwayArrivalNormalizesNumericDirection() {
        whenever(publicHolidayService.findPublicHoliday(any())).thenReturn(null)
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        whenever(
            subwayService.getArrival(
                eq(station.id),
                directions = eq(listOf("up", "0")),
                weekday = eq("weekdays"),
                limit = isNull(),
                currentTime = any(),
            ),
        ).thenReturn(
            listOf(
                SubwayArrivalGroup(
                    direction = "0",
                    entries =
                        listOf(
                            SubwayArrival(
                                minutes = 8,
                                terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                                isRealtime = true,
                                location = "대야미",
                                stops = 3,
                            ),
                        ),
                ),
            ),
        )

        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: [{
                            stationID: "K449",
                            direction: ["0"],
                            weekdays: ["weekdays"],
                            limit: 10
                        }],
                    }) {
                        stationID
                        arrival {
                            direction
                            entries {
                                minutes
                                location
                            }
                        }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )

        val arrival = result[0]["arrival"] as List<*>
        val group = arrival[0] as Map<*, *>
        val entries = group["entries"] as List<*>
        val entry = entries[0] as Map<*, *>
        assertEquals("up", group["direction"])
        assertEquals(8, entry["minutes"])
        assertEquals("대야미", entry["location"])
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 숫자 하행과 일요일 필터를 정규화하고 limit 없음")
    fun testSubwayArrivalNormalizesNumericDownDirectionAndSundayWithoutLimit() {
        whenever(publicHolidayService.findPublicHoliday(any())).thenReturn(null)
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        whenever(
            subwayService.getArrival(
                eq(station.id),
                directions = eq(listOf("down", "1")),
                weekday = eq("weekends"),
                limit = isNull(),
                currentTime = any(),
            ),
        ).thenReturn(
            listOf(
                SubwayArrivalGroup(
                    direction = "down",
                    entries =
                        listOf(
                            SubwayArrival(
                                minutes = 12,
                                terminal = SubwayOriginTerminal(stationID = startStation.id, name = startStation.name),
                                isRealtime = true,
                                location = "정왕",
                                stops = 5,
                            ),
                        ),
                ),
            ),
        )

        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: [{
                            stationID: "K449",
                            direction: ["1"],
                            weekdays: ["sunday"],
                            limit: null
                        }],
                    }) {
                        stationID
                        arrival {
                            direction
                            entries {
                                minutes
                                location
                            }
                        }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )

        val arrival = result[0]["arrival"] as List<*>
        val group = arrival[0] as Map<*, *>
        val entries = group["entries"] as List<*>
        val entry = entries[0] as Map<*, *>
        assertEquals("down", group["direction"])
        assertEquals(12, entry["minutes"])
        assertEquals("정왕", entry["location"])
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 알 수 없는 행선 필터는 그대로 전달")
    fun testSubwayArrivalKeepsUnknownDirection() {
        whenever(publicHolidayService.findPublicHoliday(any())).thenReturn(null)
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        whenever(
            subwayService.getArrival(
                eq(station.id),
                directions = eq(listOf("side")),
                weekday = eq("weekdays"),
                limit = isNull(),
                currentTime = any(),
            ),
        ).thenReturn(emptyList())

        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: [{
                            stationID: "K449",
                            direction: ["side"],
                            weekdays: ["weekdays"],
                            limit: null
                        }],
                    }) {
                        stationID
                        arrival {
                            direction
                            entries {
                                minutes
                            }
                        }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )

        val arrival = result[0]["arrival"] as List<*>
        val group = arrival[0] as Map<*, *>
        val entries = group["entries"] as List<*>
        assertEquals("side", group["direction"])
        assertEquals(0, entries.size)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 실시간 이후 최소 간격을 두고 시간표를 붙임")
    fun testSubwayArrivalAddsTimetableAfterRealtimeGap() {
        whenever(publicHolidayService.findPublicHoliday(any())).thenReturn(null)
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        whenever(
            subwayService.getArrival(
                eq(station.id),
                directions = eq(listOf("up", "0")),
                weekday = eq("weekdays"),
                limit = isNull(),
                currentTime = any(),
            ),
        ).thenReturn(
            listOf(
                SubwayArrivalGroup(
                    direction = "up",
                    entries =
                        listOf(
                            SubwayArrival(
                                minutes = 6,
                                terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                                isRealtime = false,
                            ),
                            SubwayArrival(
                                minutes = 16,
                                terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                                isRealtime = false,
                            ),
                            SubwayArrival(
                                minutes = 20,
                                terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                                isRealtime = false,
                            ),
                            SubwayArrival(
                                minutes = 21,
                                terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                                isRealtime = false,
                            ),
                        ),
                ),
                SubwayArrivalGroup(
                    direction = "0",
                    entries =
                        listOf(
                            SubwayArrival(
                                minutes = 7,
                                terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                                isRealtime = true,
                                location = "초지",
                            ),
                            SubwayArrival(
                                minutes = 16,
                                terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                                isRealtime = true,
                                location = "정왕",
                            ),
                        ),
                ),
            ),
        )

        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: [{
                            stationID: "K449",
                            direction: ["up"],
                            weekdays: ["weekdays"],
                            limit: 10
                        }],
                    }) {
                        arrival {
                            entries {
                                minutes
                                isRealtime
                            }
                        }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )

        val arrival = result[0]["arrival"] as List<*>
        val group = arrival[0] as Map<*, *>
        val entries = group["entries"] as List<*>
        val first = entries[0] as Map<*, *>
        val second = entries[1] as Map<*, *>
        val third = entries[2] as Map<*, *>
        assertEquals(3, entries.size)
        assertEquals(7, first["minutes"])
        assertEquals(true, first["isRealtime"])
        assertEquals(16, second["minutes"])
        assertEquals(true, second["isRealtime"])
        assertEquals(21, third["minutes"])
        assertEquals(false, third["isRealtime"])
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 실시간 없이 시간표만 있으면 그대로 반환")
    fun testSubwayArrivalKeepsTimetableWhenRealtimeIsEmpty() {
        whenever(publicHolidayService.findPublicHoliday(any())).thenReturn(null)
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        whenever(
            subwayService.getArrival(
                eq(station.id),
                directions = eq(listOf("up", "0")),
                weekday = eq("weekdays"),
                limit = isNull(),
                currentTime = any(),
            ),
        ).thenReturn(
            listOf(
                SubwayArrivalGroup(
                    direction = "up",
                    entries =
                        listOf(
                            SubwayArrival(
                                minutes = 6,
                                terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                                isRealtime = false,
                            ),
                            SubwayArrival(
                                minutes = 16,
                                terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                                isRealtime = false,
                            ),
                        ),
                ),
            ),
        )

        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: [{
                            stationID: "K449",
                            direction: ["up"],
                            weekdays: ["weekdays"],
                            limit: 10
                        }],
                    }) {
                        arrival {
                            entries {
                                minutes
                                isRealtime
                            }
                        }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )

        val arrival = result[0]["arrival"] as List<*>
        val group = arrival[0] as Map<*, *>
        val entries = group["entries"] as List<*>
        val first = entries[0] as Map<*, *>
        val second = entries[1] as Map<*, *>
        assertEquals(2, entries.size)
        assertEquals(6, first["minutes"])
        assertEquals(false, first["isRealtime"])
        assertEquals(16, second["minutes"])
        assertEquals(false, second["isRealtime"])
    }

    @Test
    @DisplayName("전철 도착 정보 필터 - 실시간이 없으면 원본 목록 반환")
    fun testFilterKeepsTimetableWhenRealtimeIsEmpty() {
        val fetcher = SubwayDataFetcher(subwayService, publicHolidayService, subwayStationNameService)
        val method =
            SubwayDataFetcher::class.java.getDeclaredMethod(
                "filterTimetableAfterRealtime",
                List::class.java,
            )
        method.isAccessible = true
        val entries =
            listOf(
                SubwayArrival(
                    minutes = 6,
                    terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                    isRealtime = false,
                ),
                SubwayArrival(
                    minutes = 16,
                    terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                    isRealtime = false,
                ),
            )

        assertEquals(entries, method.invoke(fetcher, entries))
    }

    @Test
    @DisplayName("전철 도착 정보 필터 - 첫 실시간 값이 최대여도 시간표 간격 적용")
    fun testFilterUsesFirstRealtimeWhenItIsMaximum() {
        val fetcher = SubwayDataFetcher(subwayService, publicHolidayService, subwayStationNameService)
        val method =
            SubwayDataFetcher::class.java.getDeclaredMethod(
                "filterTimetableAfterRealtime",
                List::class.java,
            )
        method.isAccessible = true
        val entries =
            listOf(
                SubwayArrival(
                    minutes = 16,
                    terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                    isRealtime = true,
                    location = "정왕",
                ),
                SubwayArrival(
                    minutes = 7,
                    terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                    isRealtime = true,
                    location = "초지",
                ),
                SubwayArrival(
                    minutes = 20,
                    terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                    isRealtime = false,
                ),
                SubwayArrival(
                    minutes = 21,
                    terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name),
                    isRealtime = false,
                ),
            )

        val result = method.invoke(fetcher, entries) as List<*>

        assertEquals(listOf(entries[0], entries[1], entries[3]), result)
    }

    @Test
    @DisplayName("전철 도착 정보 필터 - 열차 번호가 있는 시간표는 시간표 간격과 무관하게 유지")
    fun testFilterKeepsNumberedTimetableInsideRealtimeWindow() {
        val fetcher = SubwayDataFetcher(subwayService, publicHolidayService, subwayStationNameService)
        val method =
            SubwayDataFetcher::class.java.getDeclaredMethod(
                "filterTimetableAfterRealtime",
                List::class.java,
            )
        method.isAccessible = true
        val terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name)
        val entries =
            listOf(
                SubwayArrival(minutes = 16, terminal = terminal, isRealtime = true, location = "정왕"),
                SubwayArrival(minutes = 10, terminal = terminal, isRealtime = false, trainNumber = "4100"),
                SubwayArrival(minutes = 12, terminal = terminal, isRealtime = false),
            )

        val result = method.invoke(fetcher, entries) as List<*>

        assertEquals(listOf(entries[0], entries[1]), result)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 실시간과 번호 있는 시간표를 시간순으로 정렬하고 같은 분이면 실시간 우선")
    fun testSubwayArrivalIsChronologicalAcrossRealtimeAndNumberedTimetable() {
        whenever(publicHolidayService.findPublicHoliday(any())).thenReturn(null)
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))
        val terminal = SubwayOriginTerminal(stationID = terminalStation.id, name = terminalStation.name)
        whenever(
            subwayService.getArrival(
                eq(station.id),
                directions = eq(listOf("up", "0")),
                weekday = eq("weekdays"),
                limit = isNull(),
                currentTime = any(),
            ),
        ).thenReturn(
            listOf(
                SubwayArrivalGroup(
                    direction = "up",
                    entries =
                        listOf(
                            SubwayArrival(minutes = 2, terminal = terminal, isRealtime = false, trainNumber = "6433"),
                            SubwayArrival(minutes = 9, terminal = terminal, isRealtime = false, trainNumber = "6435"),
                            SubwayArrival(minutes = 48, terminal = terminal, isRealtime = false, trainNumber = "6437"),
                        ),
                ),
                SubwayArrivalGroup(
                    direction = "0",
                    entries =
                        listOf(
                            SubwayArrival(minutes = 9, terminal = terminal, isRealtime = true, location = "안산", trainNumber = "4557"),
                            SubwayArrival(minutes = 114, terminal = terminal, isRealtime = true, location = "한티", trainNumber = "6543"),
                        ),
                ),
            ),
        )

        val result =
            dgsQueryExecutor.executeAndExtractJsonPath<List<Map<String, Any>>>(
                """
                {
                    subway(input: {
                        keys: [{ stationID: "K449", direction: ["up"], weekdays: ["weekdays"], limit: 10 }],
                    }) {
                        arrival { entries { minutes isRealtime } }
                    }
                }
                """.trimIndent(),
                "data.subway",
            )

        val entries = ((result[0]["arrival"] as List<*>)[0] as Map<*, *>)["entries"] as List<*>
        assertEquals(listOf(2, 9, 9, 48, 114), entries.map { (it as Map<*, *>)["minutes"] })
        assertEquals(listOf(false, true, false, false, true), entries.map { (it as Map<*, *>)["isRealtime"] })
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (여러 요일 필터링)")
    fun testSubwayMultipleWeekdayFilter() {
        whenever(subwayService.getStationViews(listOf(station.id))).thenReturn(listOf(createStationView()))

        val result =
            dgsQueryExecutor.execute(
                """
                {
                    subway(input: {
                        keys: [{
                            stationID: "K449",
                            direction: ["up"],
                            weekdays: ["weekdays", "weekends"],
                            limit: null
                        }],
                    }) {
                        stationID
                        name
                        order
                        arrival {
                            direction
                            entries {
                                minutes                            
                                location
                                terminal {
                                    name
                                }
                            }
                        }
                    }
                }
                """.trimIndent(),
            )
        assert(result.errors.isNotEmpty())
    }
}
