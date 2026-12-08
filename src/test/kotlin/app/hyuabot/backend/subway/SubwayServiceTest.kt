package app.hyuabot.backend.subway

import app.hyuabot.backend.codegen.types.SubwayOriginTerminal
import app.hyuabot.backend.database.entity.SubwayRealtime
import app.hyuabot.backend.database.entity.SubwayRoute
import app.hyuabot.backend.database.entity.SubwayRouteStation
import app.hyuabot.backend.database.entity.SubwayStation
import app.hyuabot.backend.database.entity.SubwayTimetable
import app.hyuabot.backend.database.exception.DurationNotValidException
import app.hyuabot.backend.database.exception.LocalTimeNotValidException
import app.hyuabot.backend.database.repository.SubwayRealtimeRepository
import app.hyuabot.backend.database.repository.SubwayRouteRepository
import app.hyuabot.backend.database.repository.SubwayStationNameRepository
import app.hyuabot.backend.database.repository.SubwayStationRepository
import app.hyuabot.backend.database.repository.SubwayTimetableRepository
import app.hyuabot.backend.database.repository.SubwayTrainStopTime
import app.hyuabot.backend.subway.domain.BulkSubwayTimetableCreateRequest
import app.hyuabot.backend.subway.domain.BulkSubwayTimetableDeleteRequest
import app.hyuabot.backend.subway.domain.CreateSubwayRouteRequest
import app.hyuabot.backend.subway.domain.CreateSubwayStationRequest
import app.hyuabot.backend.subway.domain.SubwayTimetableKey
import app.hyuabot.backend.subway.domain.SubwayTimetableRequest
import app.hyuabot.backend.subway.domain.UpdateSubwayRouteRequest
import app.hyuabot.backend.subway.domain.UpdateSubwayStationRequest
import app.hyuabot.backend.subway.exception.DuplicateSubwayRouteException
import app.hyuabot.backend.subway.exception.DuplicateSubwayStationException
import app.hyuabot.backend.subway.exception.DuplicateSubwayTimetableException
import app.hyuabot.backend.subway.exception.SubwayRouteNotFoundException
import app.hyuabot.backend.subway.exception.SubwayStartStationNotFoundException
import app.hyuabot.backend.subway.exception.SubwayStationNotFoundException
import app.hyuabot.backend.subway.exception.SubwayTerminalStationNotFoundException
import app.hyuabot.backend.subway.exception.SubwayTimetableNotFoundException
import app.hyuabot.backend.subway.service.SubwayService
import app.hyuabot.backend.utility.LocalDateTimeBuilder
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertNotNull
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argThat
import org.mockito.kotlin.doNothing
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.cache.Cache
import org.springframework.cache.CacheManager
import org.springframework.cache.support.SimpleValueWrapper
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Optional
import kotlin.test.assertEquals
import app.hyuabot.backend.codegen.types.SubwayTimetable as SubwayTimetableDto

@ExtendWith(MockitoExtension::class)
class SubwayServiceTest {
    @Mock private lateinit var nameRepository: SubwayStationNameRepository

    @Mock private lateinit var stationRepository: SubwayStationRepository

    @Mock private lateinit var routeRepository: SubwayRouteRepository

    @Mock private lateinit var timetableRepository: SubwayTimetableRepository

    @Mock private lateinit var realtimeRepository: SubwayRealtimeRepository

    @Mock private lateinit var cacheManager: CacheManager

    @InjectMocks private lateinit var service: SubwayService

    @Test
    @DisplayName("지하철 노선 목록 조회")
    fun testGetSubwayRoutes() {
        whenever(routeRepository.findAll()).thenReturn(
            listOf(
                SubwayRoute(
                    id = 1,
                    name = "1호선",
                    station = mutableListOf(),
                ),
                SubwayRoute(
                    id = 2,
                    name = "2호선",
                    station = mutableListOf(),
                ),
            ),
        )
        val routes = service.getSubwayRoutes()
        assertEquals(2, routes.size)
        assertEquals("1호선", routes[0].name)
        assertEquals("2호선", routes[1].name)
    }

    @Test
    @DisplayName("지하철 노선 생성")
    fun testCreateSubwayRoute() {
        val newRoute =
            SubwayRoute(
                id = 3,
                name = "3호선",
                station = mutableListOf(),
            )
        whenever(routeRepository.findById(3)).thenReturn(Optional.empty())
        whenever(routeRepository.save(newRoute)).thenReturn(newRoute)
        val createdRoute =
            service.createSubwayRoute(
                CreateSubwayRouteRequest(
                    id = 3,
                    name = "3호선",
                ),
            )
        assertEquals(3, createdRoute.id)
        assertEquals("3호선", createdRoute.name)
    }

    @Test
    @DisplayName("지하철 노선 생성 - 중복된 ID 예외 처리")
    fun testCreateSubwayRouteDuplicateIdException() {
        val existingRoute =
            SubwayRoute(
                id = 1,
                name = "1호선",
                station = mutableListOf(),
            )
        whenever(routeRepository.findById(1)).thenReturn(Optional.of(existingRoute))
        assertThrows<DuplicateSubwayRouteException> {
            service.createSubwayRoute(
                CreateSubwayRouteRequest(
                    id = 1,
                    name = "1호선",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 노선 항목 조회")
    fun testGetSubwayRouteById() {
        val route =
            SubwayRoute(
                id = 1,
                name = "1호선",
                station = mutableListOf(),
            )
        whenever(routeRepository.findById(1)).thenReturn(Optional.of(route))
        val foundRoute = service.getSubwayRouteById(1)
        assertEquals(1, foundRoute.id)
        assertEquals("1호선", foundRoute.name)
    }

    @Test
    @DisplayName("지하철 노선 항목 조회 - 없는 ID 예외 처리")
    fun testGetSubwayRouteByIdNotFoundException() {
        whenever(routeRepository.findById(999)).thenReturn(Optional.empty())
        assertThrows<SubwayRouteNotFoundException> {
            service.getSubwayRouteById(999)
        }
    }

    @Test
    @DisplayName("지하철 노선 수정")
    fun testUpdateSubwayRoute() {
        val existingRoute =
            SubwayRoute(
                id = 1,
                name = "1호선",
                station = mutableListOf(),
            )
        val updatedRoute =
            SubwayRoute(
                id = 1,
                name = "1호선 - 수정됨",
                station = mutableListOf(),
            )
        whenever(routeRepository.findById(1)).thenReturn(Optional.of(existingRoute))
        whenever(routeRepository.save(existingRoute)).thenReturn(updatedRoute)
        val result =
            service.updateSubwayRoute(
                1,
                UpdateSubwayRouteRequest(name = "1호선 - 수정됨"),
            )
        assertEquals(1, result.id)
        assertEquals("1호선 - 수정됨", result.name)
    }

    @Test
    @DisplayName("지하철 노선 수정 - 없는 ID 예외 처리")
    fun testUpdateSubwayRouteNotFoundException() {
        whenever(routeRepository.findById(999)).thenReturn(Optional.empty())
        assertThrows<SubwayRouteNotFoundException> {
            service.updateSubwayRoute(
                999,
                UpdateSubwayRouteRequest(name = "없는 노선"),
            )
        }
    }

    @Test
    @DisplayName("지하철 노선 삭제")
    fun testDeleteSubwayRoute() {
        val existingRoute =
            SubwayRoute(
                id = 1,
                name = "1호선",
                station =
                    mutableListOf(
                        SubwayRouteStation(
                            id = "K450",
                            routeID = 1,
                            name = "중앙",
                            order = 50,
                            cumulativeTime = Duration.ofMinutes(5),
                            route = null,
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                        SubwayRouteStation(
                            id = "K251",
                            routeID = 1,
                            name = "강남",
                            order = 2,
                            cumulativeTime = Duration.ofMinutes(3),
                            route = null,
                            stationName = null,
                            realtime = null,
                            timetable = null,
                        ),
                    ),
            )
        whenever(routeRepository.findById(1)).thenReturn(Optional.of(existingRoute))
        service.deleteSubwayRoute(1)
    }

    @Test
    @DisplayName("지하철 노선 삭제 - 없는 ID 예외 처리")
    fun testDeleteSubwayRouteNotFoundException() {
        whenever(routeRepository.findById(999)).thenReturn(Optional.empty())
        assertThrows<SubwayRouteNotFoundException> {
            service.deleteSubwayRoute(999)
        }
    }

    @Test
    @DisplayName("지하철 역 목록 조회")
    fun testGetAllStations() {
        whenever(stationRepository.findAll()).thenReturn(
            listOf(
                SubwayRouteStation(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
                SubwayRouteStation(
                    id = "K251",
                    routeID = 2002,
                    name = "강남",
                    order = 2,
                    cumulativeTime = Duration.ofMinutes(3),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        val stations = service.getAllStations()
        assertEquals(2, stations.size)
        assertEquals("K450", stations[0].id)
        assertEquals("중앙", stations[0].name)
        assertEquals("K251", stations[1].id)
        assertEquals("강남", stations[1].name)
    }

    @Test
    @DisplayName("지하철 역 목록 조회 - 역 ID 필터링")
    fun testGetStationsByIds() {
        whenever(
            stationRepository.findByIdIn(
                listOf(
                    "K450",
                    "K251",
                ),
            ),
        ).thenReturn(
            listOf(
                SubwayRouteStation(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
                SubwayRouteStation(
                    id = "K251",
                    routeID = 2002,
                    name = "강남",
                    order = 2,
                    cumulativeTime = Duration.ofMinutes(3),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        val stations = service.getStations(listOf("K450", "K251"))
        assertEquals(2, stations.size)
        assertEquals("K450", stations[0].id)
        assertEquals("중앙", stations[0].name)
        assertEquals("K251", stations[1].id)
        assertEquals("강남", stations[1].name)
    }

    @Test
    @DisplayName("지하철 역 목록 조회 - 역 ID 필터링 (결과 없음)")
    fun testGetStationsByIdsNoResults() {
        whenever(
            stationRepository.findByIdIn(
                listOf(
                    "K450",
                    "K251",
                ),
            ),
        ).thenReturn(emptyList())
        val stations = service.getStations(listOf("K450", "K251"))
        assertEquals(0, stations.size)
    }

    @Test
    @DisplayName("지하철 역 목록 조회 - 역 ID 없이 필터링")
    fun testGetStationsByIdsEmpty() {
        val stations = service.getStations(emptyList())
        assertEquals(0, stations.size)
    }

    @Test
    @DisplayName("지하철 역 생성 - 역 이름 중복 없음")
    fun testCreateStation() {
        val newStation =
            SubwayRouteStation(
                id = "K300",
                routeID = 3003,
                name = "신림",
                order = 10,
                cumulativeTime = Duration.ofMinutes(7),
                route = null,
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )
        whenever(stationRepository.findById("K300")).thenReturn(Optional.empty())
        whenever(nameRepository.findByName("신림")).thenReturn(null)
        whenever(nameRepository.save(SubwayStation(name = "신림", mutableListOf()))).thenReturn(
            SubwayStation(name = "신림", mutableListOf()),
        )
        whenever(stationRepository.save(newStation)).thenReturn(newStation)
        val createdStation =
            service.createStation(
                CreateSubwayStationRequest(
                    id = "K300",
                    routeID = 3003,
                    name = "신림",
                    order = 10,
                    cumulativeTime = "00:07:00",
                ),
            )
        assertEquals("K300", createdStation.id)
        assertEquals("신림", createdStation.name)
        assertEquals(3003, createdStation.routeID)
        assertEquals(10, createdStation.order)
        assertEquals(Duration.ofMinutes(7), createdStation.cumulativeTime)
    }

    @Test
    @DisplayName("지하철 역 생성 - 역 이름 중복 있음")
    fun testCreateStationWithExistingName() {
        val newStation =
            SubwayRouteStation(
                id = "K301",
                routeID = 3003,
                name = "신림",
                order = 11,
                cumulativeTime = Duration.ofMinutes(8),
                route = null,
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )
        val existingName =
            SubwayStation(
                name = "신림",
                subwayLine = mutableListOf(),
            )
        whenever(stationRepository.findById("K301")).thenReturn(Optional.empty())
        whenever(nameRepository.findByName("신림")).thenReturn(existingName)
        whenever(stationRepository.save(newStation)).thenReturn(newStation)
        val createdStation =
            service.createStation(
                CreateSubwayStationRequest(
                    id = "K301",
                    routeID = 3003,
                    name = "신림",
                    order = 11,
                    cumulativeTime = "00:08:00",
                ),
            )
        assertEquals("K301", createdStation.id)
        assertEquals("신림", createdStation.name)
        assertEquals(3003, createdStation.routeID)
        assertEquals(11, createdStation.order)
        assertEquals(Duration.ofMinutes(8), createdStation.cumulativeTime)
    }

    @Test
    @DisplayName("지하철 역 생성 - 중복된 ID 예외 처리")
    fun testCreateStationDuplicateIdException() {
        val existingStation =
            SubwayRouteStation(
                id = "K450",
                routeID = 1004,
                name = "중앙",
                order = 50,
                cumulativeTime = Duration.ofMinutes(5),
                route = null,
                stationName = null,
                realtime = null,
                timetable = null,
            )
        whenever(stationRepository.findById("K450")).thenReturn(Optional.of(existingStation))
        assertThrows<DuplicateSubwayStationException> {
            service.createStation(
                CreateSubwayStationRequest(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = "00:05:00",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 역 생성 - 잘못된 누적 시간 형식 예외 처리")
    fun testCreateStationInvalidDurationFormatException() {
        assertThrows<DurationNotValidException> {
            service.createStation(
                CreateSubwayStationRequest(
                    id = "K302",
                    routeID = 3003,
                    name = "신림",
                    order = 12,
                    cumulativeTime = "invalid_format",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 역 항목 조회")
    fun testGetStationById() {
        val station =
            SubwayRouteStation(
                id = "K450",
                routeID = 1004,
                name = "중앙",
                order = 50,
                cumulativeTime = Duration.ofMinutes(5),
                route = null,
                stationName = null,
                realtime = null,
                timetable = null,
            )
        whenever(stationRepository.findById("K450")).thenReturn(Optional.of(station))
        val foundStation = service.getStationById("K450")
        assertEquals("K450", foundStation.id)
        assertEquals("중앙", foundStation.name)
    }

    @Test
    @DisplayName("지하철 역 항목 조회 - 없는 ID 예외 처리")
    fun testGetStationByIdNotFoundException() {
        whenever(stationRepository.findById("INVALID_ID")).thenReturn(Optional.empty())
        assertThrows<SubwayStationNotFoundException> {
            service.getStationById("INVALID_ID")
        }
    }

    @Test
    @DisplayName("지하철 역 수정 - 역 이름 제외 수정")
    fun testUpdateStationWithoutNameChange() {
        val existingStation =
            SubwayRouteStation(
                id = "K450",
                routeID = 1004,
                name = "중앙",
                order = 50,
                cumulativeTime = Duration.ofMinutes(5),
                route = null,
                stationName = null,
                realtime = null,
                timetable = null,
            )
        val updatedStation =
            SubwayRouteStation(
                id = "K450",
                routeID = 1004,
                name = "중앙",
                order = 51,
                cumulativeTime = Duration.ofMinutes(6),
                route = null,
                stationName = null,
                realtime = null,
                timetable = null,
            )
        whenever(stationRepository.findById("K450")).thenReturn(Optional.of(existingStation))
        whenever(stationRepository.save(existingStation)).thenReturn(updatedStation)
        val result =
            service.updateStation(
                "K450",
                UpdateSubwayStationRequest(
                    routeID = 1004,
                    name = "중앙",
                    order = 51,
                    cumulativeTime = "00:06:00",
                ),
            )
        assertEquals("K450", result.id)
        assertEquals("중앙", result.name)
        assertEquals(1004, result.routeID)
        assertEquals(51, result.order)
        assertEquals(Duration.ofMinutes(6), result.cumulativeTime)
    }

    @Test
    @DisplayName("지하철 역 수정 - 존재하지 않는 역 이름으로 수정")
    fun testUpdateStation() {
        val existingStation =
            SubwayRouteStation(
                id = "K450",
                routeID = 1004,
                name = "중앙",
                order = 50,
                cumulativeTime = Duration.ofMinutes(5),
                route = null,
                stationName = null,
                realtime = null,
                timetable = null,
            )
        val updatedStation =
            SubwayRouteStation(
                id = "K450",
                routeID = 1004,
                name = "중앙역 - 수정됨",
                order = 51,
                cumulativeTime = Duration.ofMinutes(6),
                route = null,
                stationName = null,
                realtime = null,
                timetable = null,
            )
        whenever(stationRepository.findById("K450")).thenReturn(Optional.of(existingStation))
        whenever(nameRepository.findByName("중앙역 - 수정됨")).thenReturn(null)
        whenever(nameRepository.save(SubwayStation(name = "중앙역 - 수정됨", mutableListOf()))).thenReturn(
            SubwayStation(name = "중앙역 - 수정됨", mutableListOf()),
        )
        whenever(nameRepository.findByName("중앙")).thenReturn(
            SubwayStation(name = "중앙", subwayLine = mutableListOf()),
        )
        whenever(stationRepository.save(existingStation)).thenReturn(updatedStation)
        val result =
            service.updateStation(
                "K450",
                UpdateSubwayStationRequest(
                    routeID = 1004,
                    name = "중앙역 - 수정됨",
                    order = 51,
                    cumulativeTime = "00:06:00",
                ),
            )
        assertEquals("K450", result.id)
        assertEquals("중앙역 - 수정됨", result.name)
        assertEquals(1004, result.routeID)
        assertEquals(51, result.order)
        assertEquals(Duration.ofMinutes(6), result.cumulativeTime)
    }

    @Test
    @DisplayName("지하철 역 수정 - 기존 역 이름으로 수정")
    fun testUpdateStationWithExistingName() {
        val existingStation =
            SubwayRouteStation(
                id = "K450",
                routeID = 1004,
                name = "중앙",
                order = 50,
                cumulativeTime = Duration.ofMinutes(5),
                route = null,
                stationName = null,
                realtime = null,
                timetable = null,
            )
        val updatedStation =
            SubwayRouteStation(
                id = "K450",
                routeID = 1004,
                name = "중앙역 - 수정됨",
                order = 51,
                cumulativeTime = Duration.ofMinutes(6),
                route = null,
                stationName = null,
                realtime = null,
                timetable = null,
            )
        whenever(stationRepository.findById("K450")).thenReturn(Optional.of(existingStation))
        whenever(nameRepository.findByName("중앙역 - 수정됨")).thenReturn(
            SubwayStation(name = "중앙역 - 수정됨", subwayLine = mutableListOf()),
        )
        whenever(nameRepository.findByName("중앙")).thenReturn(
            SubwayStation(name = "중앙", subwayLine = mutableListOf()),
        )
        whenever(stationRepository.save(existingStation)).thenReturn(updatedStation)
        val result =
            service.updateStation(
                "K450",
                UpdateSubwayStationRequest(
                    routeID = 1004,
                    name = "중앙역 - 수정됨",
                    order = 51,
                    cumulativeTime = "00:06:00",
                ),
            )
        assertEquals("K450", result.id)
        assertEquals("중앙역 - 수정됨", result.name)
        assertEquals(1004, result.routeID)
        assertEquals(51, result.order)
        assertEquals(Duration.ofMinutes(6), result.cumulativeTime)
    }

    @Test
    @DisplayName("지하철 역 수정 - 없는 ID 예외 처리")
    fun testUpdateStationNotFoundException() {
        whenever(stationRepository.findById("INVALID_ID")).thenReturn(Optional.empty())
        assertThrows<SubwayStationNotFoundException> {
            service.updateStation(
                "INVALID_ID",
                UpdateSubwayStationRequest(
                    routeID = 1004,
                    name = "없는 역",
                    order = 1,
                    cumulativeTime = "00:01:00",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 역 수정 - 잘못된 누적 시간 형식 예외 처리")
    fun testUpdateStationInvalidDurationFormatException() {
        val existingStation =
            SubwayRouteStation(
                id = "K450",
                routeID = 1004,
                name = "중앙",
                order = 50,
                cumulativeTime = Duration.ofMinutes(5),
                route = null,
                stationName = null,
                realtime = null,
                timetable = null,
            )
        whenever(stationRepository.findById("K450")).thenReturn(Optional.of(existingStation))
        assertThrows<DurationNotValidException> {
            service.updateStation(
                "K450",
                UpdateSubwayStationRequest(
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = "invalid_format",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 역 삭제 - 역 이름 정리 포함")
    fun testDeleteStation() {
        val existingStation =
            SubwayRouteStation(
                id = "K450",
                routeID = 1004,
                name = "중앙",
                order = 50,
                cumulativeTime = Duration.ofMinutes(5),
                route = null,
                stationName = null,
                realtime = null,
                timetable = null,
            )
        whenever(stationRepository.findById("K450")).thenReturn(Optional.of(existingStation))
        whenever(nameRepository.findByName("중앙")).thenReturn(
            SubwayStation(
                name = "중앙",
                subwayLine = mutableListOf(),
            ),
        )
        service.deleteStation("K450")
        verify(stationRepository).delete(existingStation)
    }

    @Test
    @DisplayName("지하철 역 삭제 - 이름 정리 제외")
    fun testDeleteStationWithoutNameCleanup() {
        val existingStation =
            SubwayRouteStation(
                id = "K450",
                routeID = 1004,
                name = "중앙",
                order = 50,
                cumulativeTime = Duration.ofMinutes(5),
                route = null,
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )
        whenever(stationRepository.findById("K450")).thenReturn(Optional.of(existingStation))
        whenever(nameRepository.findByName("중앙")).thenReturn(
            SubwayStation(
                name = "중앙",
                subwayLine =
                    mutableListOf(
                        SubwayRouteStation(
                            id = "K249",
                            routeID = 1071,
                            name = "중앙",
                            order = 49,
                            cumulativeTime = Duration.ofMinutes(5),
                            route = null,
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                    ),
            ),
        )
        service.deleteStation("K450")
        verify(stationRepository).delete(existingStation)
    }

    @Test
    @DisplayName("지하철 역 삭제 - 없는 ID 예외 처리")
    fun testDeleteStationNotFoundException() {
        whenever(stationRepository.findById("INVALID_ID")).thenReturn(Optional.empty())
        assertThrows<SubwayStationNotFoundException> {
            service.deleteStation("INVALID_ID")
        }
    }

    @Test
    @DisplayName("지하철 시간표 목록 조회")
    fun testGetAllTimetables() {
        whenever(timetableRepository.findAll()).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K450",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:00"),
                    weekday = "weekdays",
                    heading = "up",
                    station = null,
                    startStation = null,
                    terminalStation = null,
                ),
                SubwayTimetable(
                    seq = 2,
                    stationID = "K251",
                    startStationID = "K201",
                    terminalStationID = "K256",
                    departureTime = LocalTime.parse("10:00"),
                    weekday = "weekends",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation = null,
                ),
            ),
        )
        val timetables = service.getAllTimetables()
        assertEquals(2, timetables.size)
        assertEquals(1, timetables[0].seq)
        assertEquals("K450", timetables[0].stationID)
        assertEquals(2, timetables[1].seq)
        assertEquals("K251", timetables[1].stationID)
    }

    @Test
    @DisplayName("지하철 시간표 목록 조회 - 역 ID로 필터링")
    fun testGetTimetablesByStationID() {
        whenever(timetableRepository.findByStationID("K450")).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K450",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:00"),
                    weekday = "weekdays",
                    heading = "up",
                    station = null,
                    startStation = null,
                    terminalStation = null,
                ),
            ),
        )
        val timetables = service.getTimetablesByStationID("K450")
        assertEquals(1, timetables.size)
        assertEquals(1, timetables[0].seq)
        assertEquals("K450", timetables[0].stationID)
    }

    @Test
    @DisplayName("지하철 시간표 목록 조회 - 역 ID 및 행선 필터링")
    fun testGetTimetablesByStationIDAndHeading() {
        whenever(timetableRepository.findByStationIDAndHeading("K450", "up")).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K450",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:00"),
                    weekday = "weekdays",
                    heading = "up",
                    station = null,
                    startStation = null,
                    terminalStation = null,
                ),
            ),
        )
        val timetables = service.getTimetablesByStationIDAndDirection("K450", "up")
        assertEquals(1, timetables.size)
        assertEquals(1, timetables[0].seq)
        assertEquals("K450", timetables[0].stationID)
    }

    @Test
    @DisplayName("지하철 시간표 목록 조회 - 역 ID 및 요일 필터링")
    fun testGetTimetablesByStationIDAndWeekday() {
        whenever(timetableRepository.findByStationIDAndWeekday("K450", "weekdays")).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K450",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:00"),
                    weekday = "weekdays",
                    heading = "up",
                    station = null,
                    startStation = null,
                    terminalStation = null,
                ),
            ),
        )
        val timetables = service.getTimetablesByStationIDAndWeekday("K450", "weekdays")
        assertEquals(1, timetables.size)
        assertEquals(1, timetables[0].seq)
        assertEquals("K450", timetables[0].stationID)
    }

    @Test
    @DisplayName("지하철 시간표 목록 조회 - 역 ID, 행선 및 요일 필터링")
    fun testGetTimetablesByStationIDAndHeadingAndWeekday() {
        whenever(timetableRepository.findByStationIDAndHeadingAndWeekday("K450", "up", "weekdays")).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K450",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:00"),
                    weekday = "weekdays",
                    heading = "up",
                    station = null,
                    startStation = null,
                    terminalStation = null,
                ),
            ),
        )
        val timetables = service.getTimetablesByStationIDAndDirectionAndWeekday("K450", "up", "weekdays")
        assertEquals(1, timetables.size)
        assertEquals(1, timetables[0].seq)
        assertEquals("K450", timetables[0].stationID)
    }

    @Test
    @DisplayName("지하철 시간표 목록 조회 - 복합 Key로 조회")
    fun testGetTimetablesByKeys() {
        whenever(
            timetableRepository.findByStationIdInAndHeadingInAndWeekdayIn(
                stationIDList = listOf("K450"),
                directions = listOf("up"),
                weekdayList = listOf("weekdays"),
            ),
        ).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K450",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:00"),
                    weekday = "weekdays",
                    heading = "up",
                    station = null,
                    startStation = null,
                    terminalStation = null,
                ),
            ),
        )
        val keys =
            setOf(
                SubwayTimetableKey(stationID = "K450", directions = listOf("up"), weekdays = listOf("weekdays")),
            )
        val timetables = service.getTimetable(keys)
        assertEquals(keys.size, timetables.size)
        keys.forEach { key ->
            val timetable = timetables[key]
            assertNotNull(timetable)
        }
    }

    @Test
    @DisplayName("지하철 시간표 목록 조회 - Key 없이 조회")
    fun testGetTimetablesByEmptyKey() {
        val keys = emptySet<SubwayTimetableKey>()
        val timetables = service.getTimetable(keys)
        assertEquals(0, timetables.size)
    }

    @Test
    @DisplayName("지하철 시간표 목록 조회 - 모든 Key가 행선이 없는 경우")
    fun testGetTimetablesByEmptyHeadingInKeys() {
        val keys =
            setOf(
                SubwayTimetableKey(stationID = "K450", directions = emptyList(), weekdays = listOf("weekdays")),
            )
        val timetables = service.getTimetable(keys)
        assertEquals(0, timetables.size)
    }

    @Test
    @DisplayName("지하철 시간표 목록 조회 - 모든 Key가 요일이 없는 경우")
    fun testGetTimetablesByEmptyWeekdayInKeys() {
        val keys =
            setOf(
                SubwayTimetableKey(stationID = "K450", directions = listOf("up"), weekdays = emptyList()),
            )
        val timetables = service.getTimetable(keys)
        assertEquals(0, timetables.size)
    }

    @Test
    @DisplayName("지하철 시간표 목록 조회 - 해당 Key에 맞는 시간표가 없는 경우")
    fun testGetTimetablesByKeysWithNoMatchingTimetables() {
        whenever(
            timetableRepository.findByStationIdInAndHeadingInAndWeekdayIn(
                stationIDList = listOf("K450"),
                directions = listOf("up"),
                weekdayList = listOf("weekdays"),
            ),
        ).thenReturn(emptyList())
        val keys =
            setOf(
                SubwayTimetableKey(stationID = "K450", directions = listOf("up"), weekdays = listOf("weekdays")),
            )
        val timetables = service.getTimetable(keys)
        assertEquals(keys.size, timetables.size)
        keys.forEach { key ->
            val timetable = timetables[key]
            assertNotNull(timetable)
        }
    }

    @Test
    @DisplayName("지하철 시간표 항목 조회")
    fun testGetTimetableByStationIDAndSeq() {
        val timetable =
            SubwayTimetable(
                seq = 1,
                stationID = "K450",
                startStationID = "K410",
                terminalStationID = "K456",
                departureTime = LocalTime.parse("09:00"),
                weekday = "weekdays",
                heading = "up",
                station = null,
                startStation = null,
                terminalStation = null,
            )
        whenever(timetableRepository.findById(1)).thenReturn(Optional.of(timetable))
        val foundTimetable = service.getTimetableByStationIDAndSeq("K450", 1)
        assertEquals(1, foundTimetable.seq)
        assertEquals("K450", foundTimetable.stationID)
    }

    @Test
    @DisplayName("지하철 시간표 항목 조회 - 없는 ID 예외 처리")
    fun testGetTimetableByStationIDAndSeqNotFoundException() {
        whenever(timetableRepository.findById(999)).thenReturn(Optional.empty())
        assertThrows<SubwayTimetableNotFoundException> {
            service.getTimetableByStationIDAndSeq("K450", 999)
        }
    }

    @Test
    @DisplayName("지하철 시간표 항목 조회 - 역 ID 불일치 예외 처리")
    fun testGetTimetableByStationIDAndSeqStationIDMismatchException() {
        val timetable =
            SubwayTimetable(
                seq = 1,
                stationID = "K450",
                startStationID = "K410",
                terminalStationID = "K456",
                departureTime = LocalTime.parse("09:00"),
                weekday = "weekdays",
                heading = "up",
                station = null,
                startStation = null,
                terminalStation = null,
            )
        whenever(timetableRepository.findById(1)).thenReturn(Optional.of(timetable))
        assertThrows<SubwayTimetableNotFoundException> {
            service.getTimetableByStationIDAndSeq("K251", 1)
        }
    }

    @Test
    @DisplayName("지하철 시간표 생성")
    fun testCreateTimetable() {
        val newTimetable =
            SubwayTimetable(
                seq = 3,
                stationID = "K450",
                startStationID = "K410",
                terminalStationID = "K456",
                departureTime = LocalTime.parse("11:00"),
                weekday = "weekdays",
                heading = "up",
                station = null,
                startStation = null,
                terminalStation = null,
            )
        whenever(stationRepository.findById("K450")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K410")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K410",
                    routeID = 1004,
                    name = "시청",
                    order = 10,
                    cumulativeTime = Duration.ofMinutes(0),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K456")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K456",
                    routeID = 1004,
                    name = "용산",
                    order = 60,
                    cumulativeTime = Duration.ofMinutes(10),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingAndWeekdayAndDepartureTime(
                stationID = "K450",
                heading = "up",
                weekday = "weekdays",
                departureTime = LocalTime.parse("11:00"),
            ),
        ).thenReturn(null)
        whenever(
            timetableRepository.save(
                argThat<SubwayTimetable> {
                    stationID == "K450" &&
                        startStationID == "K410" &&
                        terminalStationID == "K456" &&
                        departureTime == LocalTime.parse("11:00") &&
                        weekday == "weekdays" &&
                        heading == "up"
                },
            ),
        ).thenReturn(newTimetable)
        val createdTimetable =
            service.createTimetable(
                "K450",
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "11:00:00",
                    weekday =
                        "weekdays",
                    direction = "up",
                ),
            )
        assertEquals(3, createdTimetable.seq)
        assertEquals("K450", createdTimetable.stationID)
        assertEquals("K410", createdTimetable.startStationID)
        assertEquals("K456", createdTimetable.terminalStationID)
        assertEquals(LocalTime.parse("11:00"), createdTimetable.departureTime)
        assertEquals("weekdays", createdTimetable.weekday)
        assertEquals("up", createdTimetable.heading)
    }

    @Test
    @DisplayName("지하철 시간표 생성 - 잘못된 출발 시간 형식 예외 처리")
    fun testCreateTimetableInvalidTimeFormatException() {
        assertThrows<LocalTimeNotValidException> {
            service.createTimetable(
                "K450",
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "invalid_format",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 시간표 생성 - 없는 역 ID 예외 처리")
    fun testCreateTimetableStationNotFoundException() {
        whenever(stationRepository.findById("K450")).thenReturn(Optional.empty())
        assertThrows<SubwayStationNotFoundException> {
            service.createTimetable(
                "K450",
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "11:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 시간표 생성 - 없는 시점 역 ID 예외 처리")
    fun testCreateTimetableStartStationNotFoundException() {
        whenever(stationRepository.findById("K450")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K410")).thenReturn(Optional.empty())
        assertThrows<SubwayStartStationNotFoundException> {
            service.createTimetable(
                "K450",
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "11:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 시간표 생성 - 없는 종점 역 ID 예외 처리")
    fun testCreateTimetableTerminalStationNotFoundException() {
        whenever(stationRepository.findById("K450")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K410")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K410",
                    routeID = 1004,
                    name = "시청",
                    order = 10,
                    cumulativeTime = Duration.ofMinutes(0),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K456")).thenReturn(Optional.empty())
        assertThrows<SubwayTerminalStationNotFoundException> {
            service.createTimetable(
                "K450",
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "11:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 시간표 생성 - 중복된 시간표 예외 처리")
    fun testCreateTimetableDuplicateTimetableException() {
        whenever(stationRepository.findById("K450")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K410")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K410",
                    routeID = 1004,
                    name = "시청",
                    order = 10,
                    cumulativeTime = Duration.ofMinutes(0),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K456")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K456",
                    routeID = 1004,
                    name = "용산",
                    order = 60,
                    cumulativeTime = Duration.ofMinutes(10),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingAndWeekdayAndDepartureTime(
                stationID = "K450",
                heading = "up",
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(
            SubwayTimetable(
                seq = 1,
                stationID = "K450",
                startStationID = "K410",
                terminalStationID = "K456",
                departureTime = LocalTime.parse("09:00"),
                weekday = "weekdays",
                heading = "up",
                station = null,
                startStation = null,
                terminalStation = null,
            ),
        )
        assertThrows<DuplicateSubwayTimetableException> {
            service.createTimetable(
                "K450",
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "09:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 시간표 수정")
    fun testUpdateTimetable() {
        val existingTimetable =
            SubwayTimetable(
                seq = 1,
                stationID = "K450",
                startStationID = "K410",
                terminalStationID = "K456",
                departureTime = LocalTime.parse("09:00"),
                weekday = "weekdays",
                heading = "up",
                station = null,
                startStation = null,
                terminalStation = null,
            )
        val updatedTimetable =
            SubwayTimetable(
                seq = 1,
                stationID = "K450",
                startStationID = "K410",
                terminalStationID = "K456",
                departureTime = LocalTime.parse("10:00"),
                weekday = "weekdays",
                heading = "up",
                station = null,
                startStation = null,
                terminalStation = null,
            )
        whenever(timetableRepository.findById(1)).thenReturn(Optional.of(existingTimetable))
        whenever(stationRepository.findById("K450")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K410")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K410",
                    routeID = 1004,
                    name = "시청",
                    order = 10,
                    cumulativeTime = Duration.ofMinutes(0),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K456")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K456",
                    routeID = 1004,
                    name = "용산",
                    order = 60,
                    cumulativeTime = Duration.ofMinutes(10),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(timetableRepository.save(existingTimetable)).thenReturn(updatedTimetable)
        val result =
            service.updateTimetable(
                "K450",
                1,
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "10:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        assertEquals(1, result.seq)
        assertEquals("K450", result.stationID)
        assertEquals("K410", result.startStationID)
        assertEquals("K456", result.terminalStationID)
        assertEquals(LocalTime.parse("10:00"), result.departureTime)
        assertEquals("weekdays", result.weekday)
        assertEquals("up", result.heading)
    }

    @Test
    @DisplayName("지하철 시간표 수정 - 없는 ID 예외 처리")
    fun testUpdateTimetableNotFoundException() {
        whenever(timetableRepository.findById(999)).thenReturn(Optional.empty())
        assertThrows<SubwayTimetableNotFoundException> {
            service.updateTimetable(
                "K450",
                999,
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "10:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 시간표 수정 - 잘못된 출발 시간 형식 예외 처리")
    fun testUpdateTimetableInvalidTimeFormatException() {
        assertThrows<LocalTimeNotValidException> {
            service.updateTimetable(
                "K450",
                1,
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "invalid_format",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 시간표 수정 - 없는 역 ID 예외 처리")
    fun testUpdateTimetableStationNotFoundException() {
        val existingTimetable =
            SubwayTimetable(
                seq = 1,
                stationID = "K450",
                startStationID = "K410",
                terminalStationID = "K456",
                departureTime = LocalTime.parse("09:00"),
                weekday = "weekdays",
                heading = "up",
                station = null,
                startStation = null,
                terminalStation = null,
            )
        whenever(timetableRepository.findById(1)).thenReturn(Optional.of(existingTimetable))
        whenever(stationRepository.findById("K450")).thenReturn(Optional.empty())
        assertThrows<SubwayStationNotFoundException> {
            service.updateTimetable(
                "K450",
                1,
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "10:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 시간표 수정 - 없는 시점 역 ID 예외 처리")
    fun testUpdateTimetableStartStationNotFoundException() {
        val existingTimetable =
            SubwayTimetable(
                seq = 1,
                stationID = "K450",
                startStationID = "K410",
                terminalStationID = "K456",
                departureTime = LocalTime.parse("09:00"),
                weekday = "weekdays",
                heading = "up",
                station = null,
                startStation = null,
                terminalStation = null,
            )
        whenever(timetableRepository.findById(1)).thenReturn(Optional.of(existingTimetable))
        whenever(stationRepository.findById("K450")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K410")).thenReturn(Optional.empty())
        assertThrows<SubwayStartStationNotFoundException> {
            service.updateTimetable(
                "K450",
                1,
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "10:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 시간표 수정 - 없는 종점 역 ID 예외 처리")
    fun testUpdateTimetableTerminalStationNotFoundException() {
        val existingTimetable =
            SubwayTimetable(
                seq = 1,
                stationID = "K450",
                startStationID = "K410",
                terminalStationID = "K456",
                departureTime = LocalTime.parse("09:00"),
                weekday = "weekdays",
                heading = "up",
                station = null,
                startStation = null,
                terminalStation = null,
            )
        whenever(timetableRepository.findById(1)).thenReturn(Optional.of(existingTimetable))
        whenever(stationRepository.findById("K450")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K410")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K410",
                    routeID = 1004,
                    name = "시청",
                    order = 10,
                    cumulativeTime = Duration.ofMinutes(0),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(stationRepository.findById("K456")).thenReturn(Optional.empty())
        assertThrows<SubwayTerminalStationNotFoundException> {
            service.updateTimetable(
                "K450",
                1,
                SubwayTimetableRequest(
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "10:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        }
    }

    @Test
    @DisplayName("지하철 시간표 삭제")
    fun testDeleteTimetable() {
        val existingTimetable =
            SubwayTimetable(
                seq = 1,
                stationID = "K450",
                startStationID = "K410",
                terminalStationID = "K456",
                departureTime = LocalTime.parse("09:00"),
                weekday = "weekdays",
                heading = "up",
                station = null,
                startStation = null,
                terminalStation = null,
            )
        whenever(stationRepository.findById("K450")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(timetableRepository.findById(1)).thenReturn(Optional.of(existingTimetable))
        service.deleteTimetable("K450", 1)
        verify(timetableRepository).delete(existingTimetable)
    }

    @Test
    @DisplayName("지하철 시간표 삭제 - 없는 ID 예외 처리")
    fun testDeleteTimetableNotFoundException() {
        whenever(stationRepository.findById("K450")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K450",
                    routeID = 1004,
                    name = "중앙",
                    order = 50,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(timetableRepository.findById(999)).thenReturn(Optional.empty())
        assertThrows<SubwayTimetableNotFoundException> {
            service.deleteTimetable("K450", 999)
        }
    }

    @Test
    @DisplayName("지하철 시간표 삭제 - 존재하지 않는 역 ID 예외 처리")
    fun testDeleteTimetableStationNotFoundException() {
        assertThrows<SubwayStationNotFoundException> {
            service.deleteTimetable("K251", 1)
        }
    }

    @Test
    @DisplayName("지하철 시간표 삭제 - 역 ID 불일치 예외 처리")
    fun testDeleteTimetableStationIDMismatchException() {
        val existingTimetable =
            SubwayTimetable(
                seq = 1,
                stationID = "K450",
                startStationID = "K410",
                terminalStationID = "K456",
                departureTime = LocalTime.parse("09:00"),
                weekday = "weekdays",
                heading = "up",
                station = null,
                startStation = null,
                terminalStation = null,
            )
        whenever(stationRepository.findById("K251")).thenReturn(
            Optional.of(
                SubwayRouteStation(
                    id = "K251",
                    routeID = 1001,
                    name = "서울역",
                    order = 1,
                    cumulativeTime = Duration.ofMinutes(5),
                    route = null,
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        whenever(timetableRepository.findById(1)).thenReturn(Optional.of(existingTimetable))
        assertThrows<SubwayTimetableNotFoundException> {
            service.deleteTimetable("K251", 1)
        }
    }

    @Test
    @DisplayName("지하철 실시간 도착 정보 목록 조회")
    fun testGetAllRealtime() {
        whenever(realtimeRepository.findAll()).thenReturn(
            listOf(
                SubwayRealtime(
                    stationID = "K450",
                    heading = "up",
                    order = 1,
                    location = "중앙",
                    remainingStop = 2,
                    remainingTime = Duration.ofMinutes(5),
                    terminalStationID = "K410",
                    trainNumber = "1234",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = true,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation = null,
                ),
                SubwayRealtime(
                    stationID = "K251",
                    heading = "down",
                    order = 2,
                    location = "서울역",
                    remainingStop = 3,
                    remainingTime = Duration.ofMinutes(7),
                    terminalStationID = "K201",
                    trainNumber = "5678",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = true,
                    status = 100,
                    station = null,
                    terminalStation = null,
                ),
            ),
        )
        val realtimeList = service.getRealtimeList()
        assertEquals(2, realtimeList.size)
        assertEquals("K450", realtimeList[0].stationID)
        assertEquals("K251", realtimeList[1].stationID)
    }

    @Test
    @DisplayName("지하철 실시간 도착 정보 목록 조회 - 역 ID 및 행선 필터링")
    fun testGetRealtimeByStationIDAndHeading() {
        whenever(
            realtimeRepository.findByStationIDAndHeadingIn(
                stationID = "K450",
                directions = listOf("up", "down"),
            ),
        ).thenReturn(
            listOf(
                SubwayRealtime(
                    stationID = "K450",
                    heading = "up",
                    order = 1,
                    location = "중앙",
                    remainingStop = 2,
                    remainingTime = Duration.ofMinutes(5),
                    terminalStationID = "K410",
                    trainNumber = "1234",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = true,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation = null,
                ),
                SubwayRealtime(
                    stationID = "K450",
                    heading = "down",
                    order = 2,
                    location = "서울역",
                    remainingStop = 3,
                    remainingTime = Duration.ofMinutes(7),
                    terminalStationID = "K409",
                    trainNumber = "5678",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = true,
                    status = 100,
                    station = null,
                    terminalStation = null,
                ),
            ),
        )
        val realtimeList = service.getRealtimeList("K450", directions = listOf("up", "down"))
        assertEquals(2, realtimeList.size)
        assertEquals(true, realtimeList.all { it.stationID == "K450" })
        assertEquals(true, realtimeList.all { it.heading in listOf("up", "down") })
    }

    @Test
    @DisplayName("지하철 실시간 도착 정보 목록 조회 - 역 ID 및 행선 필터링 (행선 없는 경우)")
    fun testGetRealtimeByStationIDAndHeadingEmpty() {
        val realtimeList = service.getRealtimeList("K450", directions = emptyList())
        assertEquals(0, realtimeList.size)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (행선 없는 경우)")
    fun testGetArrivalWithEmptyHeading() {
        val arrivalList = service.getArrival("K450", directions = emptyList(), weekday = "weekdays")
        assertEquals(0, arrivalList.size)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (정상)")
    fun testGetArrival() {
        val now = LocalTime.parse("09:00")
        whenever(realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down"))).thenReturn(
            listOf(
                SubwayRealtime(
                    stationID = "K449",
                    heading = "down",
                    order = 49,
                    location = "금정",
                    remainingStop = 9,
                    remainingTime = Duration.ofMinutes(16),
                    terminalStationID = "K456",
                    trainNumber = "1234",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(160),
                            route =
                                SubwayRoute(
                                    id = 1004,
                                    name = "4호선",
                                    station = mutableListOf(),
                                ),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K449",
                    startStationID = "K409",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:25"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(160),
                            route =
                                SubwayRoute(
                                    id = 1004,
                                    name = "4호선",
                                    station = mutableListOf(),
                                ),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeBefore(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.of(4, 0),
            ),
        ).thenReturn(emptyList())
        val arrivals =
            service.getArrival(
                stationID = "K449",
                directions = listOf("down"),
                weekday = "weekdays",
                currentTime = now,
            )

        assertEquals(1, arrivals.size)
        assertEquals("down", arrivals[0].direction)
        assertEquals(2, arrivals[0].entries.size)
        assertEquals(16, arrivals[0].entries[0].minutes)
        assertEquals(true, arrivals[0].entries[0].isRealtime)
        assertEquals(25, arrivals[0].entries[1].minutes)
        assertEquals(false, arrivals[0].entries[1].isRealtime)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (열차 번호로 지연 시간 계산)")
    fun testGetArrivalWithDelay() {
        val route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf())
        val otherRoute = SubwayRoute(id = 1075, name = "수인분당선", station = mutableListOf())

        fun routeStation(
            id: String,
            routeID: Int,
            name: String,
            route: SubwayRoute,
        ) = SubwayRouteStation(
            id = id,
            routeID = routeID,
            name = name,
            order = 1,
            cumulativeTime = Duration.ZERO,
            route = route,
            stationName = null,
            realtime = mutableListOf(),
            timetable = mutableListOf(),
        )

        fun realtime(
            trainNumber: String,
            order: Int,
            location: String,
        ) = SubwayRealtime(
            stationID = "K449",
            heading = "down",
            order = order,
            location = location,
            remainingStop = 3,
            remainingTime = Duration.ofMinutes(order.toLong()),
            terminalStationID = "K456",
            trainNumber = trainNumber,
            updatedAt = ZonedDateTime.of(2026, 12, 8, 9, 6, 0, 0, LocalDateTimeBuilder.serviceTimezone),
            isExpress = false,
            isLast = false,
            status = 1,
            station = routeStation("K449", 1004, "한대앞", route),
            terminalStation = routeStation("K456", 1004, "오이도", route),
        )

        fun scheduled(
            trainNumber: String,
            stationName: String,
            stationRoute: SubwayRoute,
            time: String,
            stationID: String = "X",
        ) = SubwayTimetable(
            seq = null,
            stationID = stationID,
            startStationID = "K409",
            terminalStationID = "K456",
            departureTime = LocalTime.parse(time),
            weekday = "weekdays",
            heading = "down",
            station = routeStation(stationID, stationRoute.id, stationName, stationRoute),
            startStation = null,
            terminalStation = routeStation("K456", 1004, "오이도", route),
            trainNumber = trainNumber,
        )
        whenever(realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down"))).thenReturn(
            listOf(
                realtime("4001", 1, "금정"), // scheduled 09:00 at 금정 -> 6 min late
                realtime("4002", 2, "금정"), // only a same-named station on another line and a different name match
                realtime("4003", 3, "금정"), // no timetable row at all
                realtime("4004", 4, "금정"), // 09:06 report vs 06:00 schedule -> implausible, discarded
            ),
        )
        whenever(
            timetableRepository.findByWeekdayAndTrainNumberIn(
                "weekdays",
                setOf("4001", "4002", "4003", "4004"),
            ),
        ).thenReturn(
            listOf(
                scheduled("4001", "산본", route, "08:50"),
                scheduled("4001", "금정", otherRoute, "08:00"),
                scheduled("4001", "금정", route, "09:00"),
                scheduled("4002", "산본", route, "09:00"),
                scheduled("4002", "금정", otherRoute, "09:00"),
                scheduled("4004", "금정", route, "06:00"),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(
            listOf(scheduled("4100", "한대앞", route, "10:00", stationID = "K449")),
        )

        val entries =
            service
                .getArrival(
                    stationID = "K449",
                    directions = listOf("down"),
                    weekday = "weekdays",
                    currentTime = LocalTime.parse("09:00"),
                )[0]
                .entries

        assertEquals(listOf(6, null, null, null), entries.filter { it.isRealtime }.map { it.delayMinutes })
        assertEquals(listOf("4100"), entries.filter { !it.isRealtime }.map { it.trainNumber })
        assertEquals(listOf(null), entries.filter { !it.isRealtime }.map { it.delayMinutes })
    }

    private val anchorRoute = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf())
    private val anchorOtherRoute = SubwayRoute(id = 1075, name = "수인분당선", station = mutableListOf())

    private fun anchorStation(
        id: String,
        name: String,
        route: SubwayRoute = anchorRoute,
    ) = SubwayRouteStation(id, route.id, name, 1, Duration.ZERO, route, null, mutableListOf(), mutableListOf())

    private fun anchorRealtime(
        trainNumber: String,
        order: Int,
        location: String,
        reportedAt: ZonedDateTime = ZonedDateTime.of(2026, 12, 8, 9, 6, 0, 0, LocalDateTimeBuilder.serviceTimezone),
    ) = SubwayRealtime(
        stationID = "K449",
        heading = "down",
        order = order,
        location = location,
        remainingStop = 3,
        remainingTime = Duration.ofMinutes(order.toLong()),
        terminalStationID = "K456",
        trainNumber = trainNumber,
        updatedAt = reportedAt,
        isExpress = false,
        isLast = false,
        status = 1,
        station = anchorStation("K449", "한대앞"),
        terminalStation = anchorStation("K456", "오이도"),
    )

    private fun anchorScheduled(
        trainNumber: String,
        at: SubwayRouteStation,
        time: String,
    ) = SubwayTimetable(
        seq = null,
        stationID = at.id,
        startStationID = "START",
        terminalStationID = "K456",
        departureTime = LocalTime.parse(time),
        weekday = "weekdays",
        heading = "down",
        station = at,
        startStation = null,
        terminalStation = anchorStation("K456", "오이도"),
        trainNumber = trainNumber,
    )

    private fun anchorStop(
        trainNumber: String?,
        at: SubwayRouteStation,
        time: String,
    ) = SubwayTrainStopTime(at.id, trainNumber, LocalTime.parse(time))

    @Test
    @DisplayName("전철 도착 정보 조회 (실시간 열차가 있는 역을 먼저 지난 시간표는 제외)")
    fun testGetArrivalDropsTimetableThatPassedRealtimeStationAheadOfIt() {
        val geumjeong = anchorStation("K409", "금정")
        val sanbon = anchorStation("K408", "산본")
        val here = anchorStation("K449", "한대앞")
        whenever(realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down"))).thenReturn(
            listOf(
                anchorRealtime("6508", 1, "금정"),
                anchorRealtime("ABC", 2, "금정"), // second train at 금정, scheduled two minutes later
                anchorRealtime("7000", 3, "금정"), // no timetable row: no anchor
                anchorRealtime("6512", 4, "산본"),
            ),
        )
        whenever(
            timetableRepository.findByWeekdayAndTrainNumberIn("weekdays", setOf("6508", "ABC", "7000", "6512")),
        ).thenReturn(
            listOf(
                anchorScheduled("6508", geumjeong, "09:00"),
                anchorScheduled("ABC", geumjeong, "09:02"),
                anchorScheduled("6512", sanbon, "08:50"),
            ),
        )
        whenever(
            timetableRepository.findStopTimesByStationIDInAndHeadingInAndWeekday(
                setOf("K409", "K408"),
                listOf("down"),
                "weekdays",
            ),
        ).thenReturn(
            listOf(
                anchorStop("6504", geumjeong, "08:55"), // through 금정 before 6508 -> gone
                anchorStop("6506", geumjeong, "09:03"), // behind both trains at 금정
                anchorStop("6510", geumjeong, "09:10"),
                anchorStop(null, geumjeong, "08:00"), // no train number
                anchorStop("6501", sanbon, "08:40"), // through 산본 before 6512 -> gone
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(
            listOf(
                anchorScheduled("6504", here, "09:10"),
                anchorScheduled("6506", here, "09:20"),
                anchorScheduled("6510", here, "09:30"),
                anchorScheduled("6404", here, "09:40"), // starts down the line: never stops at 금정 or 산본
                anchorScheduled("XYZ", here, "09:50"),
                anchorScheduled("6501", here, "09:55"),
            ),
        )

        val entries =
            service
                .getArrival(
                    stationID = "K449",
                    directions = listOf("down"),
                    weekday = "weekdays",
                    currentTime = LocalTime.parse("09:00"),
                )[0]
                .entries

        assertEquals(listOf("6506", "6510", "6404", "XYZ"), entries.filter { !it.isRealtime }.map { it.trainNumber })
        // Clients read origin to find trains starting at a station, so realtime rows must not get one.
        assertEquals(listOf(null, null, null, null), entries.filter { it.isRealtime }.map { it.origin })
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (다른 노선의 같은 이름 역은 위치로 쓰지 않음)")
    fun testGetArrivalAnchorsOnTheRealtimeTrainsOwnRoute() {
        val geumjeong = anchorStation("K409", "금정")
        val otherGeumjeong = anchorStation("OTHER", "금정", anchorOtherRoute)
        val here = anchorStation("K449", "한대앞")
        whenever(realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down"))).thenReturn(
            listOf(anchorRealtime("6508", 1, "금정")),
        )
        // The other route's row comes first; its station must not be used as the train's position.
        whenever(timetableRepository.findByWeekdayAndTrainNumberIn("weekdays", setOf("6508"))).thenReturn(
            listOf(anchorScheduled("6508", otherGeumjeong, "09:00"), anchorScheduled("6508", geumjeong, "09:00")),
        )
        whenever(
            timetableRepository.findStopTimesByStationIDInAndHeadingInAndWeekday(setOf("K409"), listOf("down"), "weekdays"),
        ).thenReturn(listOf(anchorStop("6504", geumjeong, "08:55")))
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(listOf(anchorScheduled("6504", here, "09:10"), anchorScheduled("6506", here, "09:20")))

        val entries =
            service
                .getArrival(
                    stationID = "K449",
                    directions = listOf("down"),
                    weekday = "weekdays",
                    currentTime = LocalTime.parse("09:00"),
                )[0]
                .entries

        assertEquals(listOf("6506"), entries.filter { !it.isRealtime }.map { it.trainNumber })
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (자정을 넘기는 시각도 서비스일 기준으로 비교)")
    fun testGetArrivalComparesAcrossMidnightByServiceDay() {
        val geumjeong = anchorStation("K409", "금정")
        val here = anchorStation("K449", "한대앞")
        val reportedAt = ZonedDateTime.of(2026, 12, 9, 0, 12, 0, 0, LocalDateTimeBuilder.serviceTimezone)
        whenever(realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down"))).thenReturn(
            listOf(anchorRealtime("6508", 1, "금정", reportedAt)),
        )
        whenever(timetableRepository.findByWeekdayAndTrainNumberIn("weekdays", setOf("6508"))).thenReturn(
            listOf(anchorScheduled("6508", geumjeong, "00:10")),
        )
        whenever(
            timetableRepository.findStopTimesByStationIDInAndHeadingInAndWeekday(setOf("K409"), listOf("down"), "weekdays"),
        ).thenReturn(
            listOf(
                anchorStop("6504", geumjeong, "23:50"), // before midnight: ahead of 6508
                anchorStop("6506", geumjeong, "00:20"), // after 6508
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("00:05"),
            ),
        ).thenReturn(listOf(anchorScheduled("6504", here, "00:30"), anchorScheduled("6506", here, "00:40")))

        val entries =
            service
                .getArrival(
                    stationID = "K449",
                    directions = listOf("down"),
                    weekday = "weekdays",
                    currentTime = LocalTime.parse("00:05"),
                )[0]
                .entries

        assertEquals(listOf("6506"), entries.filter { !it.isRealtime }.map { it.trainNumber })
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (지연이 비정상인 매칭은 위치로 쓰지 않음)")
    fun testGetArrivalIgnoresRealtimeTrainWithImplausibleDelayAsAnchor() {
        val geumjeong = anchorStation("K409", "금정")
        val here = anchorStation("K449", "한대앞")
        whenever(realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down"))).thenReturn(
            listOf(anchorRealtime("6508", 1, "금정")), // reported 09:06
        )
        // A row of another run: 84 minutes after the report, so the delay is rejected and so is the anchor.
        whenever(timetableRepository.findByWeekdayAndTrainNumberIn("weekdays", setOf("6508"))).thenReturn(
            listOf(anchorScheduled("6508", geumjeong, "10:30")),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(listOf(anchorScheduled("6504", here, "09:10")))

        val entries =
            service
                .getArrival(
                    stationID = "K449",
                    directions = listOf("down"),
                    weekday = "weekdays",
                    currentTime = LocalTime.parse("09:00"),
                )[0]
                .entries

        assertEquals(listOf("6504"), entries.filter { !it.isRealtime }.map { it.trainNumber })
        verify(timetableRepository, never()).findStopTimesByStationIDInAndHeadingInAndWeekday(any(), any(), any())
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (열차 번호로 실시간과 중복되는 시간표 제외)")
    fun testGetArrivalDeduplicatesTimetableByTrainNumber() {
        val route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf())
        val terminal =
            SubwayRouteStation(
                id = "K456",
                routeID = 1004,
                name = "오이도",
                order = 56,
                cumulativeTime = Duration.ZERO,
                route = route,
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )

        fun realtime(
            trainNumber: String,
            minutes: Long,
        ) = SubwayRealtime(
            stationID = "K449",
            heading = "down",
            order = minutes.toInt(),
            location = "금정",
            remainingStop = 3,
            remainingTime = Duration.ofMinutes(minutes),
            terminalStationID = "K456",
            trainNumber = trainNumber,
            updatedAt = ZonedDateTime.now(),
            isExpress = false,
            isLast = false,
            status = 1,
            station = null,
            terminalStation = terminal,
        )

        fun scheduled(
            trainNumber: String?,
            time: String,
        ) = SubwayTimetable(
            seq = null,
            stationID = "K449",
            startStationID = "K409",
            terminalStationID = "K456",
            departureTime = LocalTime.parse(time),
            weekday = "weekdays",
            heading = "down",
            station = null,
            startStation = null,
            terminalStation = terminal,
            trainNumber = trainNumber,
        )
        whenever(realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down"))).thenReturn(
            listOf(realtime("4001", 20), realtime("4002", 30)),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(
            listOf(
                scheduled("4001", "09:12"), // same train as a realtime row: dropped
                scheduled("4100", "09:10"), // numbered, not in the realtime feed: kept although before the last realtime row
                scheduled(null, "09:15"), // unnumbered and inside the realtime window: hidden by the time heuristic
                scheduled(null, "10:00"), // unnumbered and after the window: kept
            ),
        )

        val timetable =
            service
                .getArrival(
                    stationID = "K449",
                    directions = listOf("down"),
                    weekday = "weekdays",
                    currentTime = LocalTime.parse("09:00"),
                )[0]
                .entries
                .filter { !it.isRealtime }

        assertEquals(listOf("4100", null), timetable.map { it.trainNumber })
        assertEquals(listOf(10, 60), timetable.map { it.minutes })
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (정상 - Limit 적용)")
    fun testGetArrivalWithLimit() {
        val now = LocalTime.parse("09:00")
        whenever(realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down"))).thenReturn(
            listOf(
                SubwayRealtime(
                    stationID = "K449",
                    heading = "down",
                    order = 49,
                    location = "금정",
                    remainingStop = 9,
                    remainingTime = Duration.ofMinutes(16),
                    terminalStationID = "K456",
                    trainNumber = "1234",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(160),
                            route =
                                SubwayRoute(
                                    id = 1004,
                                    name = "4호선",
                                    station = mutableListOf(),
                                ),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K449",
                    startStationID = "K409",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:25"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(160),
                            route =
                                SubwayRoute(
                                    id = 1004,
                                    name = "4호선",
                                    station = mutableListOf(),
                                ),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeBefore(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.of(4, 0),
            ),
        ).thenReturn(emptyList())
        val arrivals = service.getArrival("K449", listOf("down"), "weekdays", 1, now)
        assertEquals(1, arrivals.size)
        assertEquals("down", arrivals[0].direction)
        assertEquals(1, arrivals[0].entries.size)
        assertEquals(16, arrivals[0].entries[0].minutes)
        assertEquals(true, arrivals[0].entries[0].isRealtime)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (정상 - 실시간 정보가 없는 경우)")
    fun testGetArrivalWithoutRealtime() {
        val now = LocalTime.parse("09:00")
        whenever(realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down"))).thenReturn(emptyList())
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K449",
                    startStationID = "K409",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:25"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(160),
                            route =
                                SubwayRoute(
                                    id = 1004,
                                    name = "4호선",
                                    station = mutableListOf(),
                                ),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeBefore(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.of(4, 0),
            ),
        ).thenReturn(emptyList())
        val arrivals = service.getArrival("K449", listOf("down"), "weekdays", null, now)
        assertEquals(1, arrivals.size)
        assertEquals("down", arrivals[0].direction)
        assertEquals(1, arrivals[0].entries.size)
        assertEquals(25, arrivals[0].entries[0].minutes)
        assertEquals(false, arrivals[0].entries[0].isRealtime)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (정상 - 여러 행선)")
    fun testGetArrivalMultipleDirections() {
        val currentTime = LocalTime.parse("09:00")
        whenever(
            realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("up", "down")),
        ).thenReturn(
            listOf(
                SubwayRealtime(
                    stationID = "K449",
                    heading = "down",
                    order = 49,
                    location = "금정",
                    remainingStop = 9,
                    remainingTime = Duration.ofMinutes(16),
                    terminalStationID = "K456",
                    trainNumber = "1234",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(160),
                            route =
                                SubwayRoute(
                                    id = 1004,
                                    name = "4호선",
                                    station = mutableListOf(),
                                ),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
                SubwayRealtime(
                    stationID = "K449",
                    heading = "up",
                    order = 7,
                    location = "오이도",
                    remainingStop = 7,
                    remainingTime = Duration.ofMinutes(18),
                    terminalStationID = "K409",
                    trainNumber = "1234",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K409",
                            routeID = 1004,
                            name = "당고개",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(160),
                            route =
                                SubwayRoute(
                                    id = 1004,
                                    name = "4호선",
                                    station = mutableListOf(),
                                ),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("up", "down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K449",
                    startStationID = "K410",
                    terminalStationID = "K440",
                    departureTime = LocalTime.parse("09:30"),
                    weekday = "weekdays",
                    heading = "up",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K440",
                            routeID = 1004,
                            name = "수원",
                            order = 40,
                            cumulativeTime = Duration.ofMinutes(10),
                            route = SubwayRoute(id = 1004, name = "수인분당선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
                SubwayTimetable(
                    seq = 2,
                    stationID = "K449",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:25"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "수인분당선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeBefore(
                stationID = "K449",
                heading = listOf("up", "down"),
                weekday = "weekdays",
                departureTime = LocalTime.of(4, 0),
            ),
        ).thenReturn(emptyList())

        val result =
            service.getArrival(
                stationID = "K449",
                directions = listOf("up", "down"),
                weekday = "weekdays",
                currentTime = currentTime,
            )

        assertEquals(2, result.size)
        assertEquals("up", result[0].direction)
        assertEquals(2, result[0].entries.size)
        assertEquals(18, result[0].entries[0].minutes)
        assertEquals("down", result[1].direction)
        assertEquals(2, result[1].entries.size)
        assertEquals(16, result[1].entries[0].minutes)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (정상 - 여러 행선, 특정 행선만 실시간 정보가 없는 경우)")
    fun testGetArrivalMultipleDirectionsWithPartialRealtime() {
        val currentTime = LocalTime.parse("09:00")
        whenever(
            realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("up", "down")),
        ).thenReturn(
            listOf(
                SubwayRealtime(
                    stationID = "K449",
                    heading = "up",
                    order = 7,
                    location = "오이도",
                    remainingStop = 7,
                    remainingTime = Duration.ofMinutes(18),
                    terminalStationID = "K409",
                    trainNumber = "1234",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K409",
                            routeID = 1004,
                            name = "당고개",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(160),
                            route =
                                SubwayRoute(
                                    id = 1004,
                                    name = "4호선",
                                    station = mutableListOf(),
                                ),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
                SubwayRealtime(
                    stationID = "K449",
                    heading = "up",
                    order = 7,
                    location = "오이도",
                    remainingStop = 7,
                    remainingTime = Duration.ofMinutes(18),
                    terminalStationID = "K409",
                    trainNumber = "1234",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K409",
                            routeID = 1004,
                            name = "당고개",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(160),
                            route =
                                SubwayRoute(
                                    id = 1004,
                                    name = "4호선",
                                    station = mutableListOf(),
                                ),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("up", "down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K449",
                    startStationID = "K410",
                    terminalStationID = "K440",
                    departureTime = LocalTime.parse("09:30"),
                    weekday = "weekdays",
                    heading = "up",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K440",
                            routeID = 1004,
                            name = "수원",
                            order = 40,
                            cumulativeTime = Duration.ofMinutes(10),
                            route = SubwayRoute(id = 1004, name = "수인분당선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
                SubwayTimetable(
                    seq = 2,
                    stationID = "K449",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:25"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "수인분당선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeBefore(
                stationID = "K449",
                heading = listOf("up", "down"),
                weekday = "weekdays",
                departureTime = LocalTime.of(4, 0),
            ),
        ).thenReturn(emptyList())

        val result =
            service.getArrival(
                stationID = "K449",
                directions = listOf("up", "down"),
                weekday = "weekdays",
                currentTime = currentTime,
            )

        assertEquals(2, result.size)
        assertEquals("up", result[0].direction)
        assertEquals(3, result[0].entries.size)
        assertEquals(18, result[0].entries[0].minutes)
        assertEquals("down", result[1].direction)
        assertEquals(1, result[1].entries.size)
        assertEquals(25, result[1].entries[0].minutes)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 시간표가 기준 시간보다 이전이라 필터링됨")
    fun testGetArrivalTimetableFilteredOut() {
        val now = LocalTime.parse("09:00")
        whenever(
            realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down")),
        ).thenReturn(
            listOf(
                SubwayRealtime(
                    stationID = "K449",
                    heading = "down",
                    order = 1,
                    location = "상록수",
                    remainingStop = 1,
                    remainingTime = Duration.ofMinutes(2),
                    terminalStationID = "K456",
                    trainNumber = "1234",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
                SubwayRealtime(
                    stationID = "K449",
                    heading = "down",
                    order = 2,
                    location = "반월",
                    remainingStop = 2,
                    remainingTime = Duration.ofMinutes(6),
                    terminalStationID = "K456",
                    trainNumber = "1234",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(
            listOf(
                // 09:08 < timetableStartSvcSecs (09:00 + 11min) so filtered out in-memory
                SubwayTimetable(
                    seq = 1,
                    stationID = "K449",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:08"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeBefore(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.of(4, 0),
            ),
        ).thenReturn(emptyList())

        val result =
            service.getArrival(
                stationID = "K449",
                directions = listOf("down"),
                weekday = "weekdays",
                currentTime = now,
            )

        assertEquals(1, result.size)
        assertEquals(2, result[0].entries.size)
        assertEquals(true, result[0].entries[0].isRealtime)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (정상 - 출발역 시간표는 실시간 버퍼 제외)")
    fun testGetArrivalTimetableStartStationNotFilteredOut() {
        // Trains at 1, 5, 20 mins via realtime → buffer = 25 mins
        // A timetable train that STARTS at K258 (8 mins later) must NOT be filtered out
        val now = LocalTime.parse("09:00")
        whenever(
            realtimeRepository.findByStationIDAndHeadingIn("K258", listOf("down")),
        ).thenReturn(
            listOf(
                SubwayRealtime(
                    stationID = "K258",
                    heading = "down",
                    order = 1,
                    location = "K250",
                    remainingStop = 3,
                    remainingTime = Duration.ofMinutes(1),
                    terminalStationID = "K271",
                    trainNumber = "1001",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K271",
                            routeID = 1001,
                            name = "소요산",
                            order = 71,
                            cumulativeTime = Duration.ofMinutes(60),
                            route = SubwayRoute(id = 1001, name = "1호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
                SubwayRealtime(
                    stationID = "K258",
                    heading = "down",
                    order = 2,
                    location = "K253",
                    remainingStop = 2,
                    remainingTime = Duration.ofMinutes(5),
                    terminalStationID = "K271",
                    trainNumber = "1002",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K271",
                            routeID = 1001,
                            name = "소요산",
                            order = 71,
                            cumulativeTime = Duration.ofMinutes(60),
                            route = SubwayRoute(id = 1001, name = "1호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
                SubwayRealtime(
                    stationID = "K258",
                    heading = "down",
                    order = 3,
                    location = "K255",
                    remainingStop = 1,
                    remainingTime = Duration.ofMinutes(20),
                    terminalStationID = "K271",
                    trainNumber = "1003",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = false,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K271",
                            routeID = 1001,
                            name = "소요산",
                            order = 71,
                            cumulativeTime = Duration.ofMinutes(60),
                            route = SubwayRoute(id = 1001, name = "1호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        val terminalStation =
            SubwayRouteStation(
                id = "K271",
                routeID = 1001,
                name = "소요산",
                order = 71,
                cumulativeTime = Duration.ofMinutes(60),
                route = SubwayRoute(id = 1001, name = "1호선", station = mutableListOf()),
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )
        val startStation =
            SubwayRouteStation(
                id = "K258",
                routeID = 1001,
                name = "의정부",
                order = 58,
                cumulativeTime = Duration.ofMinutes(40),
                route = SubwayRoute(id = 1001, name = "1호선", station = mutableListOf()),
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K258",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("09:00"),
            ),
        ).thenReturn(
            listOf(
                // 09:08 is within the 25-min buffer but startStationID == stationID → must NOT be filtered
                SubwayTimetable(
                    seq = 1,
                    stationID = "K258",
                    startStationID = "K258",
                    terminalStationID = "K271",
                    departureTime = LocalTime.parse("09:08"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = startStation,
                    terminalStation = terminalStation,
                ),
                // 09:30 is outside the 25-min buffer → included normally
                SubwayTimetable(
                    seq = 2,
                    stationID = "K258",
                    startStationID = "K209",
                    terminalStationID = "K271",
                    departureTime = LocalTime.parse("09:30"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation = terminalStation,
                ),
            ),
        )
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeBefore(
                stationID = "K258",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.of(4, 0),
            ),
        ).thenReturn(emptyList())

        val result =
            service.getArrival(
                stationID = "K258",
                directions = listOf("down"),
                weekday = "weekdays",
                currentTime = now,
            )

        assertEquals(1, result.size)
        // 3 realtime + 1 start-station timetable (09:08) + 1 normal timetable (09:30) = 5
        assertEquals(5, result[0].entries.size)
        // Realtime entries: 1, 5, 20 min
        assertEquals(true, result[0].entries[0].isRealtime)
        assertEquals(1, result[0].entries[0].minutes)
        assertEquals(true, result[0].entries[1].isRealtime)
        assertEquals(5, result[0].entries[1].minutes)
        // Start-station timetable at 09:08 = 8 min
        assertEquals(false, result[0].entries[2].isRealtime)
        assertEquals(8, result[0].entries[2].minutes)
        // Realtime at 20 min
        assertEquals(true, result[0].entries[3].isRealtime)
        assertEquals(20, result[0].entries[3].minutes)
        // Normal timetable at 09:30 = 30 min
        assertEquals(false, result[0].entries[4].isRealtime)
        assertEquals(30, result[0].entries[4].minutes)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 (정상 - 여러 행선, 실시간 정보 없는 경우)")
    fun testGetArrivalEmpty() {
        val currentTime = LocalTime.parse("09:00")
        whenever(
            realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down")),
        ).thenReturn(emptyList())
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = currentTime,
            ),
        ).thenReturn(emptyList())
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeBefore(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.of(4, 0),
            ),
        ).thenReturn(emptyList())

        val result =
            service.getArrival(
                stationID = "K449",
                directions = listOf("down"),
                weekday = "weekdays",
                currentTime = currentTime,
            )

        assertEquals(1, result.size)
        assertEquals(0, result[0].entries.size)
    }

    // ── Midnight-crossing tests ────────────────────────────────────────────────

    @Test
    @DisplayName("전철 도착 정보 조회 - 막차 이후 시간표 조회 시 자정 이후 열차 포함")
    fun testGetArrivalIncludesAfterMidnightTrains() {
        // currentTime = 23:30, last realtime in 40 min → timetable search starts at 00:15 (service-day)
        // Old bug: currentTime.plusMinutes(45) = 00:15 → DepartureTimeAfter(00:15) includes morning trains
        // Fix: two queries; after-midnight trains correctly included, morning trains excluded
        val currentTime = LocalTime.parse("23:30")
        whenever(
            realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down")),
        ).thenReturn(
            listOf(
                SubwayRealtime(
                    stationID = "K449",
                    heading = "down",
                    order = 1,
                    location = "금정",
                    remainingStop = 2,
                    remainingTime = Duration.ofMinutes(40),
                    terminalStationID = "K456",
                    trainNumber = "9999",
                    updatedAt = ZonedDateTime.now(),
                    isExpress = false,
                    isLast = true,
                    status = 99,
                    station = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        // DepartureTimeAfter(23:30): returns late-night train at 23:50
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("23:30"),
            ),
        ).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K449",
                    startStationID = "K409",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("23:50"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )
        // DepartureTimeBefore(04:00): after-midnight trains at 00:30, 01:10
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeBefore(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.of(4, 0),
            ),
        ).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 2,
                    stationID = "K449",
                    startStationID = "K409",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("00:30"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
                SubwayTimetable(
                    seq = 3,
                    stationID = "K449",
                    startStationID = "K409",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("01:10"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )

        val result = service.getArrival("K449", listOf("down"), "weekdays", null, currentTime)

        assertEquals(1, result.size)
        val entries = result[0].entries

        assertEquals(3, entries.size)
        assertEquals(40, entries[0].minutes)
        assertEquals(true, entries[0].isRealtime)
        assertEquals(60, entries[1].minutes)
        assertEquals(false, entries[1].isRealtime)
        assertEquals(100, entries[2].minutes)
        assertEquals(false, entries[2].isRealtime)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 자정 이후 (01:30): 남은 자정 이후 열차만 반환")
    fun testGetArrivalAfterMidnightReturnsRemainingTrains() {
        // currentTime = 01:30, service date = previous day
        // Only trains between 01:30 and 04:00 are returned
        val currentTime = LocalTime.parse("01:30")
        whenever(
            realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down")),
        ).thenReturn(emptyList())
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("01:30"),
            ),
        ).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K449",
                    startStationID = "K409",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("02:00"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation =
                        SubwayRouteStation(
                            id = "K409",
                            routeID = 1004,
                            name = "당고개",
                            order = 1,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
                // 05:30 is a morning train (>= 04:00) and should be filtered out
                SubwayTimetable(
                    seq = 2,
                    stationID = "K449",
                    startStationID = "K409",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("05:30"),
                    weekday = "weekdays",
                    heading = "down",
                    station = null,
                    startStation = null,
                    terminalStation =
                        SubwayRouteStation(
                            id = "K456",
                            routeID = 1004,
                            name = "오이도",
                            order = 56,
                            cumulativeTime = Duration.ofMinutes(20),
                            route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf()),
                            stationName = null,
                            realtime = mutableListOf(),
                            timetable = mutableListOf(),
                        ),
                ),
            ),
        )

        val result = service.getArrival("K449", listOf("down"), "weekdays", null, currentTime)

        val entries = result[0].entries
        // Only 02:00 train survives; 05:30 is filtered (>= 04:00)
        assertEquals(1, entries.size)
        assertEquals(false, entries[0].isRealtime)
        // minutes = (toServiceSeconds(02:00) - toServiceSeconds(01:30)) / 60
        //         = (86400+7200 - (86400+5400)) / 60 = 1800/60 = 30
        assertEquals(30, entries[0].minutes)
    }

    @Test
    @DisplayName("전철 도착 정보 조회 - 자정 이후 열차 없이 남은 열차 없음")
    fun testGetArrivalAfterMidnightNoTrainsLeft() {
        val currentTime = LocalTime.parse("03:50")
        whenever(
            realtimeRepository.findByStationIDAndHeadingIn("K449", listOf("down")),
        ).thenReturn(emptyList())
        whenever(
            timetableRepository.findByStationIDAndHeadingIsInAndWeekdayAndDepartureTimeAfter(
                stationID = "K449",
                heading = listOf("down"),
                weekday = "weekdays",
                departureTime = LocalTime.parse("03:50"),
            ),
        ).thenReturn(emptyList())

        val result = service.getArrival("K449", listOf("down"), "weekdays", null, currentTime)

        assertEquals(0, result[0].entries.size)
    }

    @Test
    @DisplayName("지하철 역 DTO 조회 (캐시용) - 정상")
    fun testGetStationViews() {
        whenever(stationRepository.findByIdIn(listOf("K449"))).thenReturn(
            listOf(
                SubwayRouteStation(
                    id = "K449",
                    routeID = 1004,
                    name = "한대앞",
                    order = 49,
                    cumulativeTime = Duration.ofMinutes(18),
                    route = SubwayRoute(id = 1004, name = "4호선", station = mutableListOf()),
                    stationName = null,
                    realtime = null,
                    timetable = null,
                ),
            ),
        )
        val result = service.getStationViews(listOf("K449"))
        assertEquals(1, result.size)
        assertEquals("K449", result[0].stationID)
        assertEquals("한대앞", result[0].name)
        assertEquals(49, result[0].order)
        assertEquals(18, result[0].minutes)
        assertEquals(1004, result[0].route.seq)
        assertEquals("4호선", result[0].route.name)
        assertEquals(0, result[0].realtime.size)
        assertEquals(0, result[0].timetable.size)
        assertEquals(0, result[0].arrival.size)
    }

    private fun stationEntity(
        id: String,
        name: String,
        order: Int,
    ) = SubwayRouteStation(
        id = id,
        routeID = 1004,
        name = name,
        order = order,
        cumulativeTime = Duration.ofMinutes(0),
        route = null,
        stationName = null,
        realtime = null,
        timetable = null,
    )

    private fun timetableRow() =
        SubwayTimetable(
            seq = 1,
            stationID = "K449",
            startStationID = "K456",
            terminalStationID = "K409",
            departureTime = LocalTime.parse("09:00"),
            weekday = "weekdays",
            heading = "up",
            station = null,
            startStation = stationEntity("K456", "오이도", 48),
            terminalStation = stationEntity("K409", "당고개", 1),
        )

    @Test
    @DisplayName("지하철 시간표 DTO 배치 조회 - 빈 키")
    fun testGetTimetableViewsEmpty() {
        assertEquals(0, service.getTimetableViews(emptySet()).size)
    }

    @Test
    @DisplayName("지하철 시간표 DTO 배치 조회 - 캐시 미스 + 배치 쿼리")
    fun testGetTimetableViewsCacheMiss() {
        whenever(
            timetableRepository.findByStationIdInAndHeadingInAndWeekdayIn(
                stationIDList = listOf("K449"),
                directions = listOf("up"),
                weekdayList = listOf("weekdays"),
            ),
        ).thenReturn(listOf(timetableRow()))
        val key = SubwayTimetableKey(stationID = "K449", directions = listOf("up"), weekdays = listOf("weekdays"))
        val list = service.getTimetableViews(setOf(key)).getValue(key)
        assertEquals(1, list.size)
        assertEquals("K456", list[0].origin.stationID)
        assertEquals("K409", list[0].terminal.stationID)
    }

    @Test
    @DisplayName("지하철 시간표 DTO 배치 조회 - 열차번호를 내려준다")
    fun testGetTimetableViewsExposesTrainNumber() {
        val key = SubwayTimetableKey(stationID = "K449", directions = listOf("up"), weekdays = listOf("weekdays"))
        whenever(
            timetableRepository.findByStationIdInAndHeadingInAndWeekdayIn(
                stationIDList = listOf("K449"),
                directions = listOf("up"),
                weekdayList = listOf("weekdays"),
            ),
        ).thenReturn(listOf(timetableRow().apply { trainNumber = "6543" }, timetableRow()))
        val list = service.getTimetableViews(setOf(key)).getValue(key)
        assertEquals(listOf("6543", null), list.map { it.trainNumber })
    }

    @Test
    @DisplayName("지하철 시간표 DTO 배치 조회 - 캐시 히트")
    fun testGetTimetableViewsCacheHit() {
        val key = SubwayTimetableKey(stationID = "K449", directions = listOf("up"), weekdays = listOf("weekdays"))
        val cachedDto =
            listOf(
                SubwayTimetableDto(
                    seq = 1,
                    time = LocalTime.parse("09:00"),
                    weekday = "weekdays",
                    direction = "up",
                    origin = SubwayOriginTerminal(stationID = "K456", name = "오이도"),
                    terminal = SubwayOriginTerminal(stationID = "K409", name = "당고개"),
                ),
            )
        val cache = mock<Cache>()
        whenever(cacheManager.getCache("subwayTimetable")).thenReturn(cache)
        whenever(cache.get("K449:[up]:[weekdays]")).thenReturn(SimpleValueWrapper(cachedDto))
        assertEquals(cachedDto, service.getTimetableViews(setOf(key)).getValue(key))
    }

    @Test
    @DisplayName("지하철 시간표 DTO 배치 조회 - 미스 후 캐시 저장")
    fun testGetTimetableViewsCachePut() {
        val key = SubwayTimetableKey(stationID = "K449", directions = listOf("up"), weekdays = listOf("weekdays"))
        val cache = mock<Cache>()
        whenever(cacheManager.getCache("subwayTimetable")).thenReturn(cache)
        whenever(cache.get("K449:[up]:[weekdays]")).thenReturn(null)
        whenever(
            timetableRepository.findByStationIdInAndHeadingInAndWeekdayIn(
                stationIDList = listOf("K449"),
                directions = listOf("up"),
                weekdayList = listOf("weekdays"),
            ),
        ).thenReturn(listOf(timetableRow()))
        assertEquals(1, service.getTimetableViews(setOf(key)).getValue(key).size)
        verify(cache).put(any(), any())
    }

    @Test
    @DisplayName("지하철 시간표 DTO 배치 조회 - 행선 없으면 빈 목록")
    fun testGetTimetableViewsEmptyDirections() {
        val key = SubwayTimetableKey(stationID = "K449", directions = emptyList(), weekdays = listOf("weekdays"))
        assertEquals(0, service.getTimetableViews(setOf(key)).getValue(key).size)
    }

    @Test
    @DisplayName("지하철 시간표 DTO 배치 조회 - 요일 없으면 빈 목록")
    fun testGetTimetableViewsEmptyWeekdays() {
        val key = SubwayTimetableKey(stationID = "K449", directions = listOf("up"), weekdays = emptyList())
        assertEquals(0, service.getTimetableViews(setOf(key)).getValue(key).size)
    }

    @Test
    @DisplayName("지하철 시간표 DTO 배치 조회 - 키에 맞는 시간표 없음")
    fun testGetTimetableViewsNoMatch() {
        whenever(
            timetableRepository.findByStationIdInAndHeadingInAndWeekdayIn(
                stationIDList = listOf("K449"),
                directions = listOf("up"),
                weekdayList = listOf("weekdays"),
            ),
        ).thenReturn(emptyList())
        val key = SubwayTimetableKey(stationID = "K449", directions = listOf("up"), weekdays = listOf("weekdays"))
        assertEquals(0, service.getTimetableViews(setOf(key)).getValue(key).size)
    }

    @Test
    @DisplayName("지하철 시간표 일괄 삭제 - seqList")
    fun testDeleteTimetablesBulkBySeqList() {
        val request = BulkSubwayTimetableDeleteRequest(seqList = listOf(1, 2, 3))
        doNothing().whenever(timetableRepository).deleteAllBySeqIn(listOf(1, 2, 3))
        service.deleteTimetablesBulk(request)
        verify(timetableRepository).deleteAllBySeqIn(listOf(1, 2, 3))
    }

    @Test
    @DisplayName("지하철 시간표 일괄 삭제 - stationIDs만")
    fun testDeleteTimetablesBulkByStationIDs() {
        val request = BulkSubwayTimetableDeleteRequest(stationIDs = listOf("K450", "K451"))
        doNothing().whenever(timetableRepository).deleteAllByStationIDIn(listOf("K450", "K451"))
        service.deleteTimetablesBulk(request)
        verify(timetableRepository).deleteAllByStationIDIn(listOf("K450", "K451"))
    }

    @Test
    @DisplayName("지하철 시간표 일괄 삭제 - stationIDs + direction")
    fun testDeleteTimetablesBulkByStationIDsAndDirection() {
        val request = BulkSubwayTimetableDeleteRequest(stationIDs = listOf("K450"), direction = "up")
        doNothing().whenever(timetableRepository).deleteAllByStationIDInAndHeading(listOf("K450"), "up")
        service.deleteTimetablesBulk(request)
        verify(timetableRepository).deleteAllByStationIDInAndHeading(listOf("K450"), "up")
    }

    @Test
    @DisplayName("지하철 시간표 일괄 삭제 - stationIDs + weekday")
    fun testDeleteTimetablesBulkByStationIDsAndWeekday() {
        val request = BulkSubwayTimetableDeleteRequest(stationIDs = listOf("K450"), weekday = "weekdays")
        doNothing().whenever(timetableRepository).deleteAllByStationIDInAndWeekday(listOf("K450"), "weekdays")
        service.deleteTimetablesBulk(request)
        verify(timetableRepository).deleteAllByStationIDInAndWeekday(listOf("K450"), "weekdays")
    }

    @Test
    @DisplayName("지하철 시간표 일괄 삭제 - stationIDs + direction + weekday")
    fun testDeleteTimetablesBulkByStationIDsAndDirectionAndWeekday() {
        val request = BulkSubwayTimetableDeleteRequest(stationIDs = listOf("K450"), direction = "up", weekday = "weekdays")
        doNothing().whenever(timetableRepository).deleteAllByStationIDInAndHeadingAndWeekday(listOf("K450"), "up", "weekdays")
        service.deleteTimetablesBulk(request)
        verify(timetableRepository).deleteAllByStationIDInAndHeadingAndWeekday(listOf("K450"), "up", "weekdays")
    }

    @Test
    @DisplayName("지하철 시간표 일괄 삭제 - seqList/stationIDs 둘 다 null")
    fun testDeleteTimetablesBulkInvalidRequest() {
        val request = BulkSubwayTimetableDeleteRequest()
        assertThrows<IllegalArgumentException> { service.deleteTimetablesBulk(request) }
    }

    @Test
    @DisplayName("지하철 시간표 일괄 생성")
    fun testCreateTimetablesBulk() {
        val payloads =
            listOf(
                BulkSubwayTimetableCreateRequest(
                    stationID = "K450",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "09:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        val station =
            SubwayRouteStation(
                id = "K450",
                routeID = 1,
                name = "한양대",
                order = 1,
                cumulativeTime = Duration.ZERO,
                route = null,
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )
        val startStation =
            SubwayRouteStation(
                id = "K410",
                routeID = 1,
                name = "오이도",
                order = 2,
                cumulativeTime = Duration.ZERO,
                route = null,
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )
        val terminalStation =
            SubwayRouteStation(
                id = "K456",
                routeID = 1,
                name = "소사",
                order = 3,
                cumulativeTime = Duration.ZERO,
                route = null,
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )
        whenever(stationRepository.findByIdIn(any())).thenReturn(listOf(station, startStation, terminalStation))
        whenever(timetableRepository.saveAll(any<List<SubwayTimetable>>())).thenReturn(
            listOf(
                SubwayTimetable(
                    seq = 1,
                    stationID = "K450",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = LocalTime.parse("09:00"),
                    weekday = "weekdays",
                    heading = "up",
                    station = null,
                    startStation = null,
                    terminalStation = null,
                ),
            ),
        )
        val result = service.createTimetablesBulk(payloads)
        assertEquals(1, result.size)
        assertEquals("K450", result[0].stationID)
    }

    @Test
    @DisplayName("지하철 시간표 일괄 생성 - 잘못된 시간 형식")
    fun testCreateTimetablesBulkInvalidTimeFormat() {
        val payloads =
            listOf(
                BulkSubwayTimetableCreateRequest(
                    stationID = "K450",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "invalid",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        whenever(stationRepository.findByIdIn(any())).thenReturn(emptyList())
        assertThrows<LocalTimeNotValidException> { service.createTimetablesBulk(payloads) }
    }

    @Test
    @DisplayName("지하철 시간표 일괄 생성 - 역 없음")
    fun testCreateTimetablesBulkStationNotFound() {
        val payloads =
            listOf(
                BulkSubwayTimetableCreateRequest(
                    stationID = "K999",
                    startStationID = "K410",
                    terminalStationID = "K456",
                    departureTime = "09:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        whenever(stationRepository.findByIdIn(any())).thenReturn(emptyList())
        assertThrows<SubwayStationNotFoundException> { service.createTimetablesBulk(payloads) }
    }

    @Test
    @DisplayName("지하철 시간표 일괄 생성 - 출발역 없음")
    fun testCreateTimetablesBulkStartStationNotFound() {
        val payloads =
            listOf(
                BulkSubwayTimetableCreateRequest(
                    stationID = "K450",
                    startStationID = "K999",
                    terminalStationID = "K456",
                    departureTime = "09:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        val station =
            SubwayRouteStation(
                id = "K450",
                routeID = 1,
                name = "한양대",
                order = 1,
                cumulativeTime = Duration.ZERO,
                route = null,
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )
        whenever(stationRepository.findByIdIn(any())).thenReturn(listOf(station))
        assertThrows<SubwayStartStationNotFoundException> { service.createTimetablesBulk(payloads) }
    }

    @Test
    @DisplayName("지하철 시간표 일괄 생성 - 종착역 없음")
    fun testCreateTimetablesBulkTerminalStationNotFound() {
        val payloads =
            listOf(
                BulkSubwayTimetableCreateRequest(
                    stationID = "K450",
                    startStationID = "K410",
                    terminalStationID = "K999",
                    departureTime = "09:00:00",
                    weekday = "weekdays",
                    direction = "up",
                ),
            )
        val station =
            SubwayRouteStation(
                id = "K450",
                routeID = 1,
                name = "한양대",
                order = 1,
                cumulativeTime = Duration.ZERO,
                route = null,
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )
        val startStation =
            SubwayRouteStation(
                id = "K410",
                routeID = 1,
                name = "오이도",
                order = 2,
                cumulativeTime = Duration.ZERO,
                route = null,
                stationName = null,
                realtime = mutableListOf(),
                timetable = mutableListOf(),
            )
        whenever(stationRepository.findByIdIn(any())).thenReturn(listOf(station, startStation))
        assertThrows<SubwayTerminalStationNotFoundException> { service.createTimetablesBulk(payloads) }
    }
}
