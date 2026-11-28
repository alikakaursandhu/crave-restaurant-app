package ca.tru.crave.order;

import ca.tru.crave.order.OrderDtos.EventDto;
import ca.tru.crave.order.OrderDtos.ItemDto;
import ca.tru.crave.order.OrderDtos.OrderDto;
import ca.tru.crave.order.OrderDtos.View;
import ca.tru.crave.review.ReviewRepository;
import ca.tru.crave.settings.SettingsService;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Builds order DTOs for a specific audience so each role sees only what it needs
 * (e.g. kitchen tickets have no payment details or contact info).
 */
@Component
public class OrderMapper {

    private final ReviewRepository reviews;
    private final SettingsService settings;

    public OrderMapper(ReviewRepository reviews, SettingsService settings) {
        this.reviews = reviews;
        this.settings = settings;
    }

    public OrderDto toDto(CustomerOrder o, View view) {
        boolean customer = view == View.CUSTOMER;
        boolean staff = view == View.STAFF;
        boolean kitchen = view == View.KITCHEN;
        boolean rider = view == View.RIDER;

        List<ItemDto> items = o.getItems().stream().map(i -> new ItemDto(i.getMenuItemId(), i.getItemName(),
                i.getEmoji(), i.getQuantity(), kitchen ? null : i.getUnitPrice(), kitchen ? null : i.getLineTotal(),
                i.getModifiersText(), i.getNotes(), i.getAllergens())).toList();

        List<EventDto> events = o.getEvents().stream().map(e -> new EventDto(e.getStatus(), e.getStatus().label(),
                e.getOccurredAt(), e.getNote(), customer ? roleLabel(e.getActorRole()) : e.getActorName())).toList();

        Instant eta = null;
        String etaLabel = null;
        var s = settings.get();
        switch (o.getStatus()) {
            case CONFIRMED, PREPARING -> {
                eta = o.getEstimatedReadyAt();
                etaLabel = "Estimated ready";
            }
            case OUT_FOR_DELIVERY -> {
                if (o.getOutForDeliveryAt() != null) {
                    eta = o.getOutForDeliveryAt().plusSeconds(s.getEstimatedDeliveryMinutes() * 60L);
                    etaLabel = "Estimated arrival";
                }
            }
            default -> {
            }
        }

        String riderName = o.getRider() == null ? null
                : (customer ? o.getRider().firstName() : o.getRider().getFullName());
        String deliveryState = null;
        if (o.getFulfilment() == FulfilmentType.DELIVERY) {
            deliveryState = switch (o.getStatus()) {
                case OUT_FOR_DELIVERY -> "OUT_FOR_DELIVERY";
                case DELIVERED -> "DELIVERED";
                case CANCELLED -> "CANCELLED";
                default -> o.getRider() == null ? "UNASSIGNED" : "ASSIGNED";
            };
        }

        String name = kitchen || rider ? firstNameOf(o.getCustomerName()) : o.getCustomerName();
        boolean showMoney = customer || staff;
        boolean reviewed = customer && reviews.existsByOrderId(o.getId());

        return new OrderDto(o.getId(), o.getOrderNumber(), o.getStatus(), o.getStatus().label(), o.getFulfilment(),
                o.getSource(), o.getPlacedAt(), o.getUpdatedAt(), o.getConfirmedAt(), o.getPrepStartedAt(),
                o.getReadyAt(), o.getCompletedAt(), eta, etaLabel, items,
                showMoney ? o.getSubtotal() : null, showMoney ? o.getDiscount() : null,
                showMoney ? o.getDeliveryFee() : null, showMoney ? o.getTax() : null,
                showMoney || rider ? o.getTotal() : null, showMoney ? o.getRefundedAmount() : null,
                showMoney ? o.getPromoCode() : null,
                kitchen ? null : o.getPaymentMethod(), kitchen ? null : o.getPaymentStatus(),
                name, staff || rider ? o.getCustomerPhone() : null,
                kitchen ? null : o.getDeliveryAddress(), o.getTableLabel(),
                staff ? (o.getRider() == null ? null : o.getRider().getId()) : null,
                kitchen ? null : riderName, deliveryState, o.isUrgent(), o.getCustomerNote(), o.getCancelReason(),
                events, customer && o.getStatus() == OrderStatus.PLACED,
                customer && OrderStatus.FULFILLED.contains(o.getStatus()) && !reviewed,
                o.getStatus().isFinal(), o.getVersion());
    }

    private static String firstNameOf(String full) {
        if (full == null) {
            return null;
        }
        int space = full.indexOf(' ');
        return space > 0 ? full.substring(0, space) : full;
    }

    private static String roleLabel(String role) {
        return switch (role) {
            case "CUSTOMER" -> "You";
            case "KITCHEN" -> "Kitchen";
            case "RIDER" -> "Rider";
            case "SYSTEM" -> "Crave";
            default -> "Restaurant";
        };
    }
}
