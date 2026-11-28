package ca.tru.crave.inventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * A stock-keeping ingredient. {@code onHand} is physical stock; {@code reserved} is stock
 * held for orders that are placed but not yet fulfilled.
 */
@Entity
@Table(name = "ingredients")
@Getter
@Setter
public class Ingredient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 80)
    private String name;

    /** e.g. "pcs", "kg", "L". */
    @Column(nullable = false, length = 10)
    private String unit;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal onHand = BigDecimal.ZERO;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal reserved = BigDecimal.ZERO;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal lowStockThreshold = BigDecimal.ZERO;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal reorderQuantity = BigDecimal.ZERO;

    @Column(nullable = false)
    private boolean active = true;

    public BigDecimal available() {
        return onHand.subtract(reserved);
    }

    public boolean isLow() {
        return available().compareTo(lowStockThreshold) <= 0;
    }
}
