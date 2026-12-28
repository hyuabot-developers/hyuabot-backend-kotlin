package app.hyuabot.backend.database.entity

import app.hyuabot.backend.database.key.ShuttleTimetableViewID
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.IdClass
import jakarta.persistence.Table
import org.hibernate.Hibernate
import org.hibernate.annotations.Immutable
import java.time.LocalDate
import java.time.LocalTime
import java.util.Objects

@Entity(name = "shuttle_temporary_timetable_view")
@Table(name = "shuttle_temporary_timetable_view")
@IdClass(ShuttleTimetableViewID::class)
@Immutable
class ShuttleTemporaryTimetableView(
    @Id
    @Column(name = "seq", columnDefinition = "integer", nullable = false)
    val seq: Int,
    @Column(name = "start_date", nullable = false)
    val startDate: LocalDate,
    @Column(name = "end_date", nullable = false)
    val endDate: LocalDate,
    @Column(name = "route_name", length = 15, nullable = false)
    val routeName: String,
    @Column(name = "route_tag", length = 10, nullable = false)
    val routeTag: String,
    @Id
    @Column(name = "stop_name", length = 15, nullable = false)
    val stopName: String,
    @Column(name = "departure_time", columnDefinition = "time", nullable = false)
    val departureTime: LocalTime,
    @Id
    @Column(name = "destination_group", columnDefinition = "text", nullable = false)
    val destinationGroup: String,
) {
    // Temporary trips have no period or weekday of their own, so they take the ones in effect on the service date.
    fun toTimetableView(
        periodType: String,
        weekday: Boolean,
    ) = ShuttleTimetableView(
        seq = seq,
        periodType = periodType,
        weekday = weekday,
        routeName = routeName,
        routeTag = routeTag,
        stopName = stopName,
        departureTime = departureTime,
        destinationGroup = destinationGroup,
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || Hibernate.getClass(this) != Hibernate.getClass(other)) return false
        other as ShuttleTemporaryTimetableView
        return seq == other.seq &&
            stopName == other.stopName &&
            destinationGroup == other.destinationGroup
    }

    override fun hashCode(): Int = Objects.hash(seq, stopName, destinationGroup)
}
