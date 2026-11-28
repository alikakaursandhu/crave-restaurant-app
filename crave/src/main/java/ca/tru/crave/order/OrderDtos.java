package ca.tru.crave.order;

import ca.tru.crave.order.PaymentEnums.OrderSource;
import ca.tru.crave.order.PaymentEnums.PaymentMethod;
import ca.tru.crave.order.PaymentEnums.PaymentStatus;
import ca.tru.crave.order.SimulatedPaymentGateway.CardDetails;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class OrderDtos {

    private OrderDtos() {
    }

    /** Which audience a DTO is built for - controls which personal/payment fields are included. */
    public enum View { CUSTOMER, STAFF, KITCHEN, RIDER }

    public record ItemDto(Long menuItemId, String name, String emoji, int quantity, BigDecimal unitPrice,
                          BigDecimal lineTotal, String modifiersText, String notes, String allergens) {
    }

    public record EventDto(OrderStatus status, String label, Instant at, String note, String by) {
    }

    public record OrderDto(Long id, String orderNumber, OrderStatus status, String statusLabel,
                           FulfilmentType fulfilment, OrderSource source, Instant placedAt, Instant updatedAt,
                           Instant confirmedAt, Instant prepStartedAt, Instant readyAt, Instant completedAt,
                           Instant eta, String etaLabel, List<ItemDto> items,
                           BigDecimal subtotal, BigDecimal discount, BigDecimal deliveryFee, BigDecimal tax,
                           BigDecimal total, BigDecimal refundedAmount, String promoCode,
                           PaymentMethod paymentMethod, PaymentStatus paymentStatus,
                           String customerName, String customerPhone, String deliveryAddress, String tableLabel,
                           Long riderId, String riderName, String deliveryState, boolean urgent,
                           String customerNote, String cancelReason, List<EventDto> events,
                           boolean canCancel, boolean canReview, boolean finalStatus, long version) {
    }

    public record CheckoutRequest(String idempotencyKey, PaymentMethod paymentMethod, CardDetails card,
                                  String customerNote) {
    }

    public record StatusChange(OrderStatus status, OrderStatus expectedStatus, String note) {
    }

    public record StaffOrderLine(Long menuItemId, Integer quantity, String notes, List<Long> optionIds) {
    }

    /** Order entered by service staff for a walk-in / phone customer. */
    public record StaffOrderRequest(String idempotencyKey, FulfilmentType fulfilment, String tableLabel,
                                    String customerName, String customerPhone, List<StaffOrderLine> items,
                                    PaymentMethod paymentMethod, String customerNote) {
    }

    public record ReorderResult(List<String> added, List<String> unavailable, List<String> priceChanged) {
    }

    public record RiderLoad(Long id, String name, boolean clockedIn, long activeDeliveries, int maxDeliveries,
                            boolean available) {
    }
}
