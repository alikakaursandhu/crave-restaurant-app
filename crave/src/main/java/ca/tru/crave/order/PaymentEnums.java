package ca.tru.crave.order;

/** Payment enums kept together for readability. */
public final class PaymentEnums {

    private PaymentEnums() {
    }

    public enum PaymentMethod {
        /** Simulated online card payment at checkout. */
        CARD_ONLINE,
        /** Customer will pay at the counter / table; staff collects later. */
        PAY_AT_RESTAURANT,
        CASH,
        CARD_TERMINAL
    }

    public enum PaymentStatus {
        UNPAID,
        PAID,
        PARTIALLY_REFUNDED,
        REFUNDED
    }

    public enum OrderSource {
        ONLINE,
        STAFF
    }
}
