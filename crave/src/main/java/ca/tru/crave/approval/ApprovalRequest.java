package ca.tru.crave.approval;

import ca.tru.crave.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/** Staff actions that need a manager's approval: refunds and stock adjustments. */
@Entity
@Table(name = "approval_requests")
@Getter
@Setter
public class ApprovalRequest {

    public enum Type { REFUND, STOCK_ADJUSTMENT }

    public enum Status { PENDING, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "request_type", nullable = false, length = 20)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status = Status.PENDING;

    private Long orderId;

    private Long ingredientId;

    /** Refund amount, or signed stock quantity change. */
    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal amount;

    @Column(nullable = false, length = 200)
    private String reason;

    @Column(nullable = false, length = 200)
    private String summary;

    @ManyToOne(optional = false)
    private User requestedBy;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(length = 120)
    private String decidedBy;

    private Instant decidedAt;

    @Column(length = 200)
    private String decisionNote;
}
