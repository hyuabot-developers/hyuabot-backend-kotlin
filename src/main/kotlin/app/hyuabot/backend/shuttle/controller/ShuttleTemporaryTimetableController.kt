package app.hyuabot.backend.shuttle.controller

import app.hyuabot.backend.database.entity.ShuttleTemporaryTimetable
import app.hyuabot.backend.shuttle.domain.ShuttleTemporaryTimetableListResponse
import app.hyuabot.backend.shuttle.domain.ShuttleTemporaryTimetableRequest
import app.hyuabot.backend.shuttle.domain.ShuttleTemporaryTimetableResponse
import app.hyuabot.backend.shuttle.exception.DuplicateShuttleTemporaryTimetableException
import app.hyuabot.backend.shuttle.exception.InvalidShuttleTemporaryTimetableException
import app.hyuabot.backend.shuttle.exception.ShuttleRouteNotFoundException
import app.hyuabot.backend.shuttle.exception.ShuttleTemporaryTimetableNotFoundException
import app.hyuabot.backend.shuttle.service.ShuttleTemporaryTimetableService
import app.hyuabot.backend.utility.LocalDateTimeBuilder
import app.hyuabot.backend.utility.ResponseBuilder
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RequestMapping("/api/v1/shuttle/temporary-timetable")
@RestController
@Tag(name = "Shuttle", description = "셔틀버스 관련 API")
class ShuttleTemporaryTimetableController(
    private val service: ShuttleTemporaryTimetableService,
) {
    @GetMapping
    @Operation(summary = "셔틀버스 임시 차량 목록 조회")
    fun getAll(): ShuttleTemporaryTimetableListResponse = ShuttleTemporaryTimetableListResponse(service.getAll().map { it.toResponse() })

    @GetMapping("/{seq}")
    @Operation(summary = "셔틀버스 임시 차량 조회")
    fun get(
        @PathVariable seq: Int,
    ): ShuttleTemporaryTimetableResponse = service.get(seq).toResponse()

    @PostMapping
    @Operation(summary = "셔틀버스 임시 차량 생성")
    fun create(
        @RequestBody request: ShuttleTemporaryTimetableRequest,
    ): ResponseEntity<ShuttleTemporaryTimetableResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(service.create(request).toResponse())

    @PutMapping("/{seq}")
    @Operation(summary = "셔틀버스 임시 차량 수정")
    fun update(
        @PathVariable seq: Int,
        @RequestBody request: ShuttleTemporaryTimetableRequest,
    ): ShuttleTemporaryTimetableResponse = service.update(seq, request).toResponse()

    @DeleteMapping("/{seq}")
    @Operation(summary = "셔틀버스 임시 차량 삭제")
    fun delete(
        @PathVariable seq: Int,
    ): ResponseEntity<Void> {
        service.delete(seq)
        return ResponseEntity.noContent().build()
    }

    @ExceptionHandler(ShuttleTemporaryTimetableNotFoundException::class)
    fun handleNotFound(): ResponseEntity<ResponseBuilder.Message> =
        ResponseBuilder.response(
            HttpStatus.NOT_FOUND,
            ResponseBuilder.Message("SHUTTLE_TEMPORARY_TIMETABLE_NOT_FOUND"),
        )

    @ExceptionHandler(ShuttleRouteNotFoundException::class)
    fun handleRouteNotFound(): ResponseEntity<ResponseBuilder.Message> =
        ResponseBuilder.response(
            HttpStatus.NOT_FOUND,
            ResponseBuilder.Message("SHUTTLE_ROUTE_NOT_FOUND"),
        )

    @ExceptionHandler(InvalidShuttleTemporaryTimetableException::class)
    fun handleInvalid(exception: InvalidShuttleTemporaryTimetableException): ResponseEntity<ResponseBuilder.Message> =
        ResponseBuilder.response(
            HttpStatus.BAD_REQUEST,
            ResponseBuilder.Message(exception.message),
        )

    @ExceptionHandler(DuplicateShuttleTemporaryTimetableException::class)
    fun handleDuplicate(): ResponseEntity<ResponseBuilder.Message> =
        ResponseBuilder.response(
            HttpStatus.CONFLICT,
            ResponseBuilder.Message("DUPLICATE_SHUTTLE_TEMPORARY_TIMETABLE"),
        )

    private fun ShuttleTemporaryTimetable.toResponse() =
        ShuttleTemporaryTimetableResponse(
            seq = requireNotNull(seq),
            startDate = LocalDateTimeBuilder.convertLocalDateToString(startDate),
            endDate = LocalDateTimeBuilder.convertLocalDateToString(endDate),
            routeName = routeName,
            departureTime = LocalDateTimeBuilder.convertLocalTimeToString(shuttlecockTime),
        )
}
