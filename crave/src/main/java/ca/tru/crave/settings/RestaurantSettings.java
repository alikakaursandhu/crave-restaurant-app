package ca.tru.crave.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import lombok.Getter;
import lombok.Setter;

/** Single-row table holding restaurant-wide settings (Manager FR 7). */
@Entity
@Table(name = "restaurant_settings")
@Getter
@Setter
public class RestaurantSettings {

    public static final long SINGLETON_ID = 1L;

    @Id
    private Long id = SINGLETON_ID;

    @Column(nullable = false, length = 80)
    private String restaurantName;

    @Column(nullable = false, length = 200)
    private String address;

    @Column(nullable = false, length = 20)
    private String phone;

    @Column(nullable = false, length = 120)
    private String email;

    /** Sales tax applied to (subtotal - discount + delivery fee), e.g. 0.0500 for 5% GST. */
    @Column(nullable = false, precision = 6, scale = 4)
    private BigDecimal taxRate;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal deliveryFee;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal minDeliverySubtotal;

    @Column(nullable = false)
    private LocalTime openTime;

    @Column(nullable = false)
    private LocalTime closeTime;

    @Column(nullable = false)
    private boolean acceptingOnlineOrders = true;

    /** When false, service staff must confirm each new online order before the kitchen sees it. */
    @Column(nullable = false)
    private boolean autoConfirmOrders;

    @Column(nullable = false)
    private int maxActiveDeliveriesPerRider;

    @Column(nullable = false)
    private int estimatedPrepMinutes;

    @Column(nullable = false)
    private int estimatedDeliveryMinutes;

    @Column(length = 120)
    private String updatedBy;

    private Instant updatedAt;
}
