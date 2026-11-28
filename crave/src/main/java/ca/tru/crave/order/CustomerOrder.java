package ca.tru.crave.order;

import ca.tru.crave.order.PaymentEnums.OrderSource;
import ca.tru.crave.order.PaymentEnums.PaymentMethod;
import ca.tru.crave.order.PaymentEnums.PaymentStatus;
import ca.tru.crave.user.User;
import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * An order. Prices and totals are copied in at checkout so later menu or settings changes
 * never alter completed orders (Manager FR 5 and FR 7).
 */
@Entity
@Table(name = "orders", indexes = {
        @Index(name = "ix_orders_status", columnList = "status"),
        @Index(name = "ix_orders_placed", columnList = "placed_at"),
        @Index(name = "ix_orders_customer", columnList = "customer_id")})
@Getter
@Setter
public class CustomerOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String orderNumber;

    /** One order per checkout submission: a repeated request with the same key returns the same order. */
    @Column(unique = true, length = 64)
    private String idempotencyKey;

    @ManyToOne(fetch = FetchType.LAZY)
    private User customer;

    @Column(nullable = false, length = 120)
    private String customerName;

    @Column(length = 20)
    private String customerPhone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private FulfilmentType fulfilment;

    @Column(length = 250)
    private String deliveryAddress;

    @Column(length = 10)
    private String tableLabel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_source", nullable = false, length = 10)
    private OrderSource source;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal subtotal;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal discount;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal deliveryFee;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal tax;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal total;

    @Column(nullable = false, precision = 6, scale = 4)
    private BigDecimal taxRate;

    @Column(length = 30)
    private String promoCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus paymentStatus;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    @ManyToOne(fetch = FetchType.LAZY)
    private User rider;

    @Column(nullable = false)
    private boolean urgent;

    /** Guards Manager FR 4: ingredients are deducted only once per fulfilled order. */
    @Column(nullable = false)
    private boolean inventoryDeducted;

    @Column(nullable = false)
    private boolean holdsReleased;

    @Column(length = 300)
    private String customerNote;

    @Column(nullable = false)
    private Instant placedAt;

    private Instant confirmedAt;
    private Instant prepStartedAt;
    private Instant readyAt;
    private Instant outForDeliveryAt;
    private Instant completedAt;
    private Instant cancelledAt;

    @Column(length = 200)
    private String cancelReason;

    private Instant estimatedReadyAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("occurredAt ASC, id ASC")
    private List<OrderStatusEvent> events = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderIngredientHold> holds = new ArrayList<>();

    public BigDecimal paidAmount() {
        return paymentStatus == PaymentStatus.UNPAID ? BigDecimal.ZERO : total;
    }
}
