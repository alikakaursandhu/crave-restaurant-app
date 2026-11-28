package ca.tru.crave.order;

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
import lombok.NoArgsConstructor;

/** The exact stock held for an order, so release/consumption is unaffected by later recipe edits. */
@Entity
@Table(name = "order_ingredient_holds")
@Getter
@NoArgsConstructor
public class OrderIngredientHold {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private CustomerOrder order;

    @ManyToOne(optional = false)
    private Ingredient ingredient;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    public OrderIngredientHold(CustomerOrder order, Ingredient ingredient, BigDecimal quantity) {
        this.order = order;
        this.ingredient = ingredient;
        this.quantity = quantity;
    }
}
