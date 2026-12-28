package app.hyuabot.backend.database.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.SequenceGenerator
import jakarta.persistence.Table
import org.hibernate.Hibernate
import java.time.LocalDate
import java.time.LocalTime

@Entity(name = "shuttle_temporary_timetable")
@Table(name = "shuttle_temporary_timetable")
@SequenceGenerator(name = "shuttle_temporary_timetable_seq_seq", allocationSize = 1)
class ShuttleTemporaryTimetable(
    @Id
    @Column(name = "seq", columnDefinition = "integer")
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "shuttle_temporary_timetable_seq_seq")
    val seq: Int? = null,
    @Column(name = "route_name", length = 15, nullable = false)
    var routeName: String,
    @Column(name = "start_date", nullable = false)
    var startDate: LocalDate,
    @Column(name = "end_date", nullable = false)
    var endDate: LocalDate,
    @Column(name = "shuttlecock_time", columnDefinition = "time", nullable = false)
    var shuttlecockTime: LocalTime,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || Hibernate.getClass(this) != Hibernate.getClass(other)) return false
        other as ShuttleTemporaryTimetable
        return seq != null && seq == other.seq
    }

    override fun hashCode(): Int = Hibernate.getClass(this).hashCode()
}
