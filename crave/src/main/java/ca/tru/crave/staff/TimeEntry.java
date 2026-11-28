package ca.tru.crave.staff;

import ca.tru.crave.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/** Attendance record. An employee can have at most one open entry (no clock-out yet). */
@Entity
@Table(name = "time_entries")
@Getter
@Setter
public class TimeEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private User employee;

    @Column(nullable = false)
    private Instant clockIn;

    private Instant clockOut;
}
