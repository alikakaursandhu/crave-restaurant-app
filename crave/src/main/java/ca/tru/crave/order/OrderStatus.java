package ca.tru.crave.order;

import java.util.EnumSet;
import java.util.Set;

/**
 * Order life cycle shared by every role (customer tracking, kitchen, service, delivery).
 * Only the transitions listed here are allowed.
 */
public enum OrderStatus {
    PLACED,
    CONFIRMED,
    PREPARING,
    READY,
    OUT_FOR_DELIVERY,
    DELIVERED,
    COLLECTED,
    SERVED,
    CANCELLED;

    public static final Set<OrderStatus> FINAL = EnumSet.of(DELIVERED, COLLECTED, SERVED, CANCELLED);
    public static final Set<OrderStatus> FULFILLED = EnumSet.of(DELIVERED, COLLECTED, SERVED);
    public static final Set<OrderStatus> ACTIVE = EnumSet.of(PLACED, CONFIRMED, PREPARING, READY, OUT_FOR_DELIVERY);

    public boolean isFinal() {
        return FINAL.contains(this);
    }

    public boolean canMoveTo(OrderStatus next, FulfilmentType type) {
        return switch (this) {
            case PLACED -> next == CONFIRMED || next == CANCELLED;
            case CONFIRMED -> next == PREPARING || next == CANCELLED;
            case PREPARING -> next == READY || next == CANCELLED;
            case READY -> switch (type) {
                case DELIVERY -> next == OUT_FOR_DELIVERY || next == CANCELLED;
                case PICKUP -> next == COLLECTED || next == CANCELLED;
                case DINE_IN -> next == SERVED || next == CANCELLED;
            };
            case OUT_FOR_DELIVERY -> next == DELIVERED || next == READY; // READY = delivery failed, back to restaurant
            default -> false;
        };
    }

    public String label() {
        return switch (this) {
            case PLACED -> "Placed";
            case CONFIRMED -> "Confirmed";
            case PREPARING -> "Preparing";
            case READY -> "Ready";
            case OUT_FOR_DELIVERY -> "Out for delivery";
            case DELIVERED -> "Delivered";
            case COLLECTED -> "Collected";
            case SERVED -> "Served";
            case CANCELLED -> "Cancelled";
        };
    }
}
