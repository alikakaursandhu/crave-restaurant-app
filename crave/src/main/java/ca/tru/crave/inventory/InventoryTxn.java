package ca.tru.crave.inventory;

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
import lombok.NoArgsConstructor;

/** Stock ledger: receipts, holds for orders, releases, usage and approved adjustments (Manager FR 4). */
@Entity
@Table(name = "inventory_txns")
@Getter
@NoArgsConstructor
public class InventoryTxn {

    public enum Type { RECEIPT, HOLD, RELEASE, CONSUMED, ADJUSTMENT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Ingredient ingredient;

    @Enumerated(EnumType.STRING)
    @Column(name = "txn_type", nullable = false, length = 20)
    private Type type;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    private Long orderId;

    @Column(length = 200)
    private String reason;

    @Column(nullable = false, length = 120)
    private String actorName;

    @Column(nullable = false)
    private Instant createdAt;

    public InventoryTxn(Ingredient ingredient, Type type, BigDecimal quantity, Long orderId, String reason,
                        String actorName, Instant createdAt) {
        this.ingredient = ingredient;
        this.type = type;
        this.quantity = quantity;
        this.orderId = orderId;
        this.reason = reason;
        this.actorName = actorName;
        this.createdAt = createdAt;
    }
}
