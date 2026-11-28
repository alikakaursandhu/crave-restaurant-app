package ca.tru.crave.reservation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/** One seating of a table (walk-in or reservation). Used for table-turnover analytics. */
@Entity
@Table(name = "table_sessions")
@Getter
@Setter
public class TableSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private RestaurantTable diningTable;

    @ManyToOne
    private Reservation reservation;

    @Column(nullable = false)
    private int partySize;

    @Column(length = 120)
    private String guestName;

    @Column(nullable = false)
    private Instant seatedAt;

    private Instant clearedAt;

    @Column(nullable = false, length = 120)
    private String seatedBy;
}
