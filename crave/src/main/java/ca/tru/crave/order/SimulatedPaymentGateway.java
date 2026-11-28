package ca.tru.crave.order;

import ca.tru.crave.common.ApiException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Simulated card processor for the prototype (real payment processing is out of scope).
 * <ul>
 *   <li>Any Luhn-valid number with a future expiry and 3-4 digit CVC is approved.</li>
 *   <li>4000 0000 0000 0002 is always declined, so the failure path can be demonstrated.</li>
 * </ul>
 * The full card number is never stored or logged - only the last four digits leave this class.
 */
@Component
public class SimulatedPaymentGateway {

    public static final String DECLINE_CARD = "4000000000000002";

    private final Clock clock;

    public SimulatedPaymentGateway(Clock clock) {
        this.clock = clock;
    }

    public record CardDetails(String number, String expiry, String cvc, String nameOnCard) {
    }

    public record ChargeResult(boolean approved, String reference, String last4, String declineReason) {
    }

    public ChargeResult charge(BigDecimal amount, CardDetails card) {
        if (card == null) {
            throw ApiException.field("card", "Enter your card details.");
        }
        String digits = card.number() == null ? "" : card.number().replaceAll("[\\s-]", "");
        if (!digits.matches("\\d{13,19}") || !luhn(digits)) {
            throw ApiException.field("cardNumber", "Enter a valid card number.");
        }
        if (card.nameOnCard() == null || card.nameOnCard().isBlank()) {
            throw ApiException.field("nameOnCard", "Enter the name on the card.");
        }
        YearMonth expiry = parseExpiry(card.expiry());
        if (expiry == null) {
            throw ApiException.field("expiry", "Enter the expiry date as MM/YY.");
        }
        if (expiry.isBefore(YearMonth.now(clock))) {
            throw ApiException.field("expiry", "This card has expired.");
        }
        if (card.cvc() == null || !card.cvc().matches("\\d{3,4}")) {
            throw ApiException.field("cvc", "Enter the 3 or 4 digit security code.");
        }
        String last4 = digits.substring(digits.length() - 4);
        if (DECLINE_CARD.equals(digits)) {
            return new ChargeResult(false, null, last4, "Your card was declined by the bank.");
        }
        return new ChargeResult(true, "SIM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(), last4, null);
    }

    private static YearMonth parseExpiry(String s) {
        if (s == null || !s.trim().matches("(0[1-9]|1[0-2])\\s*/\\s*(\\d{2})")) {
            return null;
        }
        String[] parts = s.replace(" ", "").split("/");
        return YearMonth.of(2000 + Integer.parseInt(parts[1]), Integer.parseInt(parts[0]));
    }

    static boolean luhn(String digits) {
        int sum = 0;
        boolean alt = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int n = digits.charAt(i) - '0';
            if (alt) {
                n *= 2;
                if (n > 9) {
                    n -= 9;
                }
            }
            sum += n;
            alt = !alt;
        }
        return sum % 10 == 0;
    }
}
