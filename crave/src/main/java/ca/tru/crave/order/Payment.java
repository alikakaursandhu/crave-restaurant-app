package ca.tru.crave.order;

import ca.tru.crave.order.PaymentEnums.PaymentMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/**
 * A payment or refund record. Only the last 4 digits of a card are ever stored (NFR 8).
 * Refunds are stored as negative amounts.
 */
@Entity
@Table(name = "payments")
@Getter
@Setter
public class Payment {

    public enum Kind { CHARGE, REFUND }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private CustomerOrder order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Kind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMethod method;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(length = 4)
    private String cardLast4;

    @Column(nullable = false, length = 40)
    private String reference;

    @Column(length = 200)
    private String reason;

    @Column(nullable = false, length = 120)
    private String processedBy;

    @Column(nullable = false)
    private Instant createdAt;
}
