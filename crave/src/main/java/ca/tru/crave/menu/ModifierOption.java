package ca.tru.crave.menu;

import ca.tru.crave.inventory.Ingredient;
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

@Entity
@Table(name = "modifier_options")
@Getter
@Setter
public class ModifierOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private ModifierGroup group;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal priceDelta = BigDecimal.ZERO;

    @Column(nullable = false)
    private int sortOrder;

    /** Optional extra ingredient used when this option is chosen (e.g. extra cheese). */
    @ManyToOne
    private Ingredient ingredient;

    @Column(precision = 12, scale = 3)
    private BigDecimal ingredientQuantity;
}
