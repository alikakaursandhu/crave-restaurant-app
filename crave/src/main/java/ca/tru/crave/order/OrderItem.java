package ca.tru.crave.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** A snapshot of an ordered item: name, chosen options and price exactly as they were at checkout. */
@Entity
@Table(name = "order_items")
@Getter
@Setter
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private CustomerOrder order;

    /** Reference only (for reorder and analytics); the snapshot fields below are authoritative. */
    private Long menuItemId;

    @Column(nullable = false, length = 80)
    private String itemName;

    @Column(length = 16)
    private String emoji;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false)
    private int quantity;

    @Column(length = 300)
    private String modifiersText;

    /** Comma separated option ids (used when reordering). */
    @Column(length = 200)
    private String optionIds;

    @Column(length = 200)
    private String notes;

    @Column(length = 200)
    private String allergens;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal lineTotal;
}
