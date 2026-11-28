package ca.tru.crave.reservation;

import ca.tru.crave.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** A table booking covering a 90-minute window in restaurant local time. */
@Entity
@Table(name = "reservations", indexes = @Index(name = "ix_res_table_time", columnList = "dining_table_id, start_at"))
@Getter
@Setter
public class Reservation {

    public static final int DURATION_MINUTES = 90;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 16)
    private String reference;

    /** Same key -> same booking, so repeated clicks never create duplicates. */
    @Column(unique = true, length = 64)
    private String idempotencyKey;

    @ManyToOne(fetch = FetchType.LAZY)
    private User customer;

    @Column(nullable = false, length = 120)
    private String guestName;

    @Column(length = 20)
    private String phone;

    @Column(nullable = false)
    private int partySize;

    @Column(nullable = false)
    private LocalDateTime startAt;

    @Column(nullable = false)
    private LocalDateTime endAt;

    @ManyToOne(optional = false)
    private RestaurantTable diningTable;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private RestaurantTable.Zone seatingPreference;

    @Column(length = 200)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private ReservationStatus status;

    @Column(nullable = false, length = 120)
    private String createdBy;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant updatedAt;
}
