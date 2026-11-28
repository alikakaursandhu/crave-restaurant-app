package ca.tru.crave.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Status history entry recording who changed the order and when. */
@Entity
@Table(name = "order_status_events")
@Getter
@NoArgsConstructor
public class OrderStatusEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private CustomerOrder order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Column(length = 200)
    private String note;

    @Column(nullable = false, length = 120)
    private String actorName;

    @Column(nullable = false, length = 20)
    private String actorRole;

    @Column(nullable = false)
    private Instant occurredAt;

    public OrderStatusEvent(CustomerOrder order, OrderStatus status, String note, String actorName,
                            String actorRole, Instant at) {
        this.order = order;
        this.status = status;
        this.note = note;
        this.actorName = actorName;
        this.actorRole = actorRole;
        this.occurredAt = at;
    }
}
