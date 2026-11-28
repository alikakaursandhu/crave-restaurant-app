package ca.tru.crave.reservation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "restaurant_tables")
@Getter
@Setter
public class RestaurantTable {

    public enum Zone { INDOOR, OUTDOOR, WINDOW }

    public enum Status { AVAILABLE, OCCUPIED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 10)
    private String label;

    @Column(nullable = false)
    private int capacity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Zone zone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Status status = Status.AVAILABLE;

    @Column(nullable = false)
    private boolean active = true;

    /** Optimistic lock: two staff seating the same table at once -> only one succeeds. */
    @Version
    private long version;
}
