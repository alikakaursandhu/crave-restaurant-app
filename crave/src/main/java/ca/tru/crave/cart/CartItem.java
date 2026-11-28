package ca.tru.crave.cart;

import ca.tru.crave.menu.MenuItem;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.Arrays;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "cart_items")
@Getter
@Setter
public class CartItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private Cart cart;

    @ManyToOne(optional = false)
    private MenuItem menuItem;

    @Column(nullable = false)
    private int quantity;

    @Column(length = 200)
    private String notes;

    /** Sorted, comma separated modifier option ids. */
    @Column(length = 200)
    private String optionIds;

    public List<Long> optionIdList() {
        if (optionIds == null || optionIds.isBlank()) {
            return List.of();
        }
        return Arrays.stream(optionIds.split(",")).map(String::trim).filter(s -> !s.isEmpty()).map(Long::valueOf).toList();
    }
}
