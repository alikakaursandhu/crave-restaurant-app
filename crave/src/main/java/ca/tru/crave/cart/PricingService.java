package ca.tru.crave.cart;

import ca.tru.crave.common.ApiException;
import ca.tru.crave.common.Money;
import ca.tru.crave.menu.MenuItem;
import ca.tru.crave.menu.ModifierGroup;
import ca.tru.crave.menu.ModifierOption;
import ca.tru.crave.order.FulfilmentType;
import ca.tru.crave.settings.RestaurantSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * All price calculations in one place (Customer FR 4 and FR 5).
 * Totals are always recomputed on the server; the browser never decides a price.
 */
@Service
public class PricingService {

    public static final int MIN_QTY = 1;
    public static final int MAX_QTY = 20;
    public static final int MAX_NOTE = 200;

    private final PromotionRepository promotions;

    public PricingService(PromotionRepository promotions) {
        this.promotions = promotions;
    }

    public record Totals(BigDecimal subtotal, BigDecimal discount, BigDecimal deliveryFee, BigDecimal tax,
                         BigDecimal total, String promoCode, String promoMessage, boolean promoApplied) {
    }

    /** Checks the chosen options against the item's option groups and returns them in a stable order. */
    public List<ModifierOption> resolveOptions(MenuItem item, Collection<Long> optionIds) {
        Set<Long> wanted = new HashSet<>(optionIds == null ? List.of() : optionIds);
        Map<Long, ModifierOption> byId = new HashMap<>();
        for (ModifierGroup g : item.getModifierGroups()) {
            for (ModifierOption o : g.getOptions()) {
                byId.put(o.getId(), o);
            }
        }
        for (Long id : wanted) {
            if (!byId.containsKey(id)) {
                throw ApiException.badRequest("One of the selected options is no longer offered. Please re-select your options.");
            }
        }
        List<ModifierOption> chosen = new ArrayList<>();
        for (ModifierGroup g : item.getModifierGroups()) {
            List<ModifierOption> inGroup = g.getOptions().stream().filter(o -> wanted.contains(o.getId())).toList();
            if (g.isRequired() && inGroup.isEmpty()) {
                throw ApiException.field("options", "Please choose " + g.getName().toLowerCase() + ".");
            }
            if (inGroup.size() > g.getMaxSelect()) {
                throw ApiException.field("options", "You can choose up to " + g.getMaxSelect() + " for "
                        + g.getName().toLowerCase() + ".");
            }
            chosen.addAll(inGroup);
        }
        return chosen;
    }

    public static void checkQuantityAndNotes(int quantity, String notes) {
        if (quantity < MIN_QTY || quantity > MAX_QTY) {
            throw ApiException.field("quantity", "Invalid quantity - choose between 1 and 20.");
        }
        if (notes != null && notes.length() > MAX_NOTE) {
            throw ApiException.field("notes", "Notes must be 200 characters or fewer.");
        }
    }

    public BigDecimal unitPrice(MenuItem item, Collection<ModifierOption> options) {
        BigDecimal price = item.getPrice();
        for (ModifierOption o : options) {
            price = price.add(o.getPriceDelta());
        }
        return Money.of(price.max(BigDecimal.ZERO));
    }

    public static String describe(Collection<ModifierOption> options) {
        return String.join(", ", options.stream().map(ModifierOption::getName).toList());
    }

    public Optional<Promotion> findValidPromo(String code, LocalDate today) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return promotions.findByCodeIgnoreCase(code.trim())
                .filter(Promotion::isActive)
                .filter(p -> !today.isBefore(p.getValidFrom()) && !today.isAfter(p.getValidTo()));
    }

    public Totals totals(BigDecimal subtotal, FulfilmentType fulfilment, String promoCode,
                         RestaurantSettings settings, LocalDate today) {
        subtotal = Money.of(subtotal);
        BigDecimal discount = Money.ZERO;
        String promoMessage = null;
        boolean applied = false;
        String normalizedCode = promoCode == null || promoCode.isBlank() ? null : promoCode.trim().toUpperCase();
        if (normalizedCode != null) {
            Optional<Promotion> promo = findValidPromo(normalizedCode, today);
            if (promo.isEmpty()) {
                promoMessage = "Promo code is invalid or has expired.";
            } else if (subtotal.compareTo(promo.get().getMinSubtotal()) < 0) {
                promoMessage = "Add $" + promo.get().getMinSubtotal().subtract(subtotal).setScale(2, RoundingMode.HALF_UP)
                        + " more to use " + normalizedCode + ".";
            } else {
                Promotion p = promo.get();
                discount = p.getType() == Promotion.Type.PERCENT
                        ? subtotal.multiply(p.getDiscountValue()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                        : Money.of(p.getDiscountValue());
                discount = discount.min(subtotal);
                promoMessage = p.getDescription();
                applied = true;
            }
        }
        BigDecimal deliveryFee = fulfilment == FulfilmentType.DELIVERY ? Money.of(settings.getDeliveryFee()) : Money.ZERO;
        BigDecimal taxable = subtotal.subtract(discount).add(deliveryFee);
        BigDecimal tax = taxable.multiply(settings.getTaxRate()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = taxable.add(tax).setScale(2, RoundingMode.HALF_UP);
        return new Totals(subtotal, discount, deliveryFee, tax, total, normalizedCode, promoMessage, applied);
    }
}
