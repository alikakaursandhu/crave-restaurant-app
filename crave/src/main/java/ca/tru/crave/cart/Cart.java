package ca.tru.crave.cart;

import ca.tru.crave.order.FulfilmentType;
import ca.tru.crave.user.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** Server-side shopping cart (one per customer) so the cart survives refreshes and devices. */
@Entity
@Table(name = "carts")
@Getter
@Setter
public class Cart {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false)
    private User customer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private FulfilmentType fulfilment = FulfilmentType.PICKUP;

    @Column(length = 250)
    private String deliveryAddress;

    @Column(length = 10)
    private String tableLabel;

    @Column(length = 30)
    private String promoCode;

    @Column(nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "cart", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<CartItem> items = new ArrayList<>();
}
