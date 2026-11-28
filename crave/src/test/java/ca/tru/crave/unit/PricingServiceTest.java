package ca.tru.crave.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ca.tru.crave.cart.PricingService;
import ca.tru.crave.cart.PricingService.Totals;
import ca.tru.crave.cart.Promotion;
import ca.tru.crave.cart.PromotionRepository;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.order.FulfilmentType;
import ca.tru.crave.settings.RestaurantSettings;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Customer FR 4/5: prices, discounts, fees and taxes are recalculated correctly. */
class PricingServiceTest {

    private PricingService pricing;
    private RestaurantSettings settings;
    private final LocalDate today = LocalDate.of(2026, 11, 25);

    @BeforeEach
    void setUp() {
        PromotionRepository repo = mock(PromotionRepository.class);
        when(repo.findByCodeIgnoreCase("WELCOME10")).thenReturn(Optional.of(promo("WELCOME10", Promotion.Type.PERCENT, "10", "0", 0, 10)));
        when(repo.findByCodeIgnoreCase("CRAVE5")).thenReturn(Optional.of(promo("CRAVE5", Promotion.Type.FIXED, "5", "30", 0, 10)));
        when(repo.findByCodeIgnoreCase("OLD")).thenReturn(Optional.of(promo("OLD", Promotion.Type.PERCENT, "20", "0", -30, -1)));
        pricing = new PricingService(repo);
        settings = new RestaurantSettings();
        settings.setTaxRate(new BigDecimal("0.0500"));
        settings.setDeliveryFee(new BigDecimal("4.99"));
    }

    private Promotion promo(String code, Promotion.Type type, String value, String min, int from, int to) {
        Promotion p = new Promotion();
        p.setCode(code);
        p.setDescription(code);
        p.setType(type);
        p.setDiscountValue(new BigDecimal(value));
        p.setMinSubtotal(new BigDecimal(min));
        p.setValidFrom(today.plusDays(from));
        p.setValidTo(today.plusDays(to));
        return p;
    }

    @Test
    void pickupTotalsIncludeTaxOnly() {
        Totals t = pricing.totals(new BigDecimal("20.00"), FulfilmentType.PICKUP, null, settings, today);
        assertThat(t.deliveryFee()).isEqualByComparingTo("0");
        assertThat(t.tax()).isEqualByComparingTo("1.00");
        assertThat(t.total()).isEqualByComparingTo("21.00");
    }

    @Test
    void deliveryAddsFeeAndTaxesIt() {
        Totals t = pricing.totals(new BigDecimal("20.00"), FulfilmentType.DELIVERY, null, settings, today);
        assertThat(t.deliveryFee()).isEqualByComparingTo("4.99");
        assertThat(t.tax()).isEqualByComparingTo("1.25"); // 5% of 24.99 = 1.2495 -> 1.25
        assertThat(t.total()).isEqualByComparingTo("26.24");
    }

    @Test
    void percentPromoIsApplied() {
        Totals t = pricing.totals(new BigDecimal("40.00"), FulfilmentType.PICKUP, "welcome10", settings, today);
        assertThat(t.promoApplied()).isTrue();
        assertThat(t.discount()).isEqualByComparingTo("4.00");
        assertThat(t.total()).isEqualByComparingTo("37.80");
    }

    @Test
    void fixedPromoNeedsMinimumSubtotal() {
        Totals low = pricing.totals(new BigDecimal("25.00"), FulfilmentType.PICKUP, "CRAVE5", settings, today);
        assertThat(low.promoApplied()).isFalse();
        assertThat(low.promoMessage()).contains("Add $5.00 more");
        Totals ok = pricing.totals(new BigDecimal("30.00"), FulfilmentType.PICKUP, "CRAVE5", settings, today);
        assertThat(ok.discount()).isEqualByComparingTo("5.00");
    }

    @Test
    void expiredOrUnknownPromoIsRejected() {
        assertThat(pricing.totals(new BigDecimal("30"), FulfilmentType.PICKUP, "OLD", settings, today).promoApplied()).isFalse();
        assertThat(pricing.totals(new BigDecimal("30"), FulfilmentType.PICKUP, "NOPE", settings, today).promoMessage())
                .isEqualTo("Promo code is invalid or has expired.");
    }

    @Test
    void quantityAndNotesAreValidated() {
        PricingService.checkQuantityAndNotes(1, null);
        PricingService.checkQuantityAndNotes(20, "x".repeat(200));
        assertThatThrownBy(() -> PricingService.checkQuantityAndNotes(0, null)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> PricingService.checkQuantityAndNotes(21, null)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> PricingService.checkQuantityAndNotes(1, "x".repeat(201)))
                .hasMessageContaining("200 characters");
    }
}
