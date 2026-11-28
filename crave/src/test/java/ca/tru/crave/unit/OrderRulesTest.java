package ca.tru.crave.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ca.tru.crave.common.ApiException;
import ca.tru.crave.order.FulfilmentType;
import ca.tru.crave.order.OrderStatus;
import ca.tru.crave.order.SimulatedPaymentGateway;
import ca.tru.crave.order.SimulatedPaymentGateway.CardDetails;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** Shared status rules (kitchen mock-up: only Confirmed -> Preparing -> Ready) and the simulated card processor. */
class OrderRulesTest {

    @Test
    void kitchenFlowOnlyMovesForward() {
        assertThat(OrderStatus.CONFIRMED.canMoveTo(OrderStatus.PREPARING, FulfilmentType.PICKUP)).isTrue();
        assertThat(OrderStatus.PREPARING.canMoveTo(OrderStatus.READY, FulfilmentType.PICKUP)).isTrue();
        assertThat(OrderStatus.CONFIRMED.canMoveTo(OrderStatus.READY, FulfilmentType.PICKUP)).isFalse();
        assertThat(OrderStatus.READY.canMoveTo(OrderStatus.PREPARING, FulfilmentType.PICKUP)).isFalse();
    }

    @Test
    void cancelledOrdersCanNeverBePrepared() {
        for (OrderStatus next : OrderStatus.values()) {
            assertThat(OrderStatus.CANCELLED.canMoveTo(next, FulfilmentType.DELIVERY)).isFalse();
        }
    }

    @Test
    void completionDependsOnFulfilment() {
        assertThat(OrderStatus.READY.canMoveTo(OrderStatus.OUT_FOR_DELIVERY, FulfilmentType.DELIVERY)).isTrue();
        assertThat(OrderStatus.READY.canMoveTo(OrderStatus.OUT_FOR_DELIVERY, FulfilmentType.PICKUP)).isFalse();
        assertThat(OrderStatus.READY.canMoveTo(OrderStatus.COLLECTED, FulfilmentType.PICKUP)).isTrue();
        assertThat(OrderStatus.READY.canMoveTo(OrderStatus.SERVED, FulfilmentType.DINE_IN)).isTrue();
        assertThat(OrderStatus.OUT_FOR_DELIVERY.canMoveTo(OrderStatus.READY, FulfilmentType.DELIVERY))
                .as("failed delivery returns to the restaurant").isTrue();
    }

    private final SimulatedPaymentGateway gateway = new SimulatedPaymentGateway(
            Clock.fixed(Instant.parse("2026-11-25T20:00:00Z"), ZoneId.of("America/Vancouver")));

    @Test
    void testCardIsApprovedAndOnlyLastFourAreKept() {
        var result = gateway.charge(BigDecimal.TEN, new CardDetails("4242 4242 4242 4242", "12/28", "123", "Emma"));
        assertThat(result.approved()).isTrue();
        assertThat(result.last4()).isEqualTo("4242");
        assertThat(result.reference()).startsWith("SIM-");
    }

    @Test
    void declineCardIsDeclined() {
        var result = gateway.charge(BigDecimal.TEN, new CardDetails("4000 0000 0000 0002", "12/28", "123", "Emma"));
        assertThat(result.approved()).isFalse();
    }

    @Test
    void invalidCardDetailsAreRejected() {
        assertThatThrownBy(() -> gateway.charge(BigDecimal.TEN, new CardDetails("1234 5678 9012 3456", "12/28", "123", "E")))
                .isInstanceOf(ApiException.class).hasMessageContaining("valid card number");
        assertThatThrownBy(() -> gateway.charge(BigDecimal.TEN, new CardDetails("4242424242424242", "01/20", "123", "E")))
                .hasMessageContaining("expired");
        assertThatThrownBy(() -> gateway.charge(BigDecimal.TEN, new CardDetails("4242424242424242", "12/28", "1", "E")))
                .hasMessageContaining("security code");
    }
}
