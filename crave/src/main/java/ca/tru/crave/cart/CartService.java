package ca.tru.crave.cart;

import ca.tru.crave.cart.PricingService.Totals;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.common.Money;
import ca.tru.crave.menu.MenuItem;
import ca.tru.crave.menu.MenuItemRepository;
import ca.tru.crave.menu.MenuService;
import ca.tru.crave.menu.ModifierOption;
import ca.tru.crave.order.FulfilmentType;
import ca.tru.crave.reservation.RestaurantTableRepository;
import ca.tru.crave.settings.RestaurantSettings;
import ca.tru.crave.settings.SettingsService;
import ca.tru.crave.user.User;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Shopping cart management (Customer FR 5). Every change recalculates all totals. */
@Service
public class CartService {

    private final CartRepository carts;
    private final MenuItemRepository menuItems;
    private final MenuService menuService;
    private final PricingService pricing;
    private final SettingsService settings;
    private final RestaurantTableRepository tables;
    private final Clock clock;

    public CartService(CartRepository carts, MenuItemRepository menuItems, MenuService menuService,
                       PricingService pricing, SettingsService settings, RestaurantTableRepository tables, Clock clock) {
        this.carts = carts;
        this.menuItems = menuItems;
        this.menuService = menuService;
        this.pricing = pricing;
        this.settings = settings;
        this.tables = tables;
        this.clock = clock;
    }

    public record CartLine(Long id, Long menuItemId, String name, String emoji, int quantity, String notes,
                           String optionsText, List<Long> optionIds, BigDecimal unitPrice, BigDecimal lineTotal,
                           boolean available, String issue) {
    }

    public record CartDto(List<CartLine> items, int itemCount, FulfilmentType fulfilment, String deliveryAddress,
                          String tableLabel, String promoCode, String promoMessage, boolean promoApplied,
                          BigDecimal subtotal, BigDecimal discount, BigDecimal deliveryFee, BigDecimal tax,
                          BigDecimal total, BigDecimal taxRatePercent, List<String> issues, boolean canCheckout) {
    }

    /** A fully validated line used by checkout. */
    public record PricedLine(MenuItem item, List<ModifierOption> options, int quantity, String notes,
                             BigDecimal unitPrice, BigDecimal lineTotal) {
    }

    public record AddItem(Long menuItemId, Integer quantity, String notes, List<Long> optionIds) {
    }

    public record UpdateItem(Integer quantity, String notes) {
    }

    public record Fulfilment(FulfilmentType fulfilment, String deliveryAddress, String tableLabel) {
    }

    @Transactional
    public Cart cartFor(User customer) {
        return carts.findByCustomerId(customer.getId()).orElseGet(() -> {
            Cart c = new Cart();
            c.setCustomer(customer);
            c.setDeliveryAddress(customer.getDefaultAddress());
            c.setUpdatedAt(clock.instant());
            return carts.save(c);
        });
    }

    @Transactional
    public CartDto view(User customer) {
        return toDto(cartFor(customer));
    }

    /** Validation failures happen before any change, so they must not poison a caller's transaction (reorder). */
    @Transactional(noRollbackFor = ApiException.class)
    public CartDto add(User customer, AddItem req) {
        if (req.menuItemId() == null) {
            throw ApiException.badRequest("Choose an item to add.");
        }
        int qty = req.quantity() == null ? 1 : req.quantity();
        String notes = clean(req.notes());
        PricingService.checkQuantityAndNotes(qty, notes);
        MenuItem item = menuItems.findById(req.menuItemId())
                .orElseThrow(() -> ApiException.notFound("This menu item could not be found."));
        List<ModifierOption> options = pricing.resolveOptions(item, req.optionIds());
        String reason = menuService.unavailableReason(item, qty, options);
        if (reason != null) {
            throw ApiException.conflict(item.getName() + " is unavailable (" + reason.toLowerCase() + ") and can't be added.");
        }
        String key = options.stream().map(ModifierOption::getId).sorted().map(String::valueOf)
                .collect(Collectors.joining(","));
        Cart cart = cartFor(customer);
        CartItem existing = cart.getItems().stream()
                .filter(ci -> ci.getMenuItem().getId().equals(item.getId())
                        && Objects.equals(nullIfEmpty(ci.getOptionIds()), nullIfEmpty(key))
                        && Objects.equals(ci.getNotes(), notes))
                .findFirst().orElse(null);
        if (existing != null) {
            int newQty = existing.getQuantity() + qty;
            if (newQty > PricingService.MAX_QTY) {
                throw ApiException.field("quantity", "You can order at most 20 of the same item.");
            }
            existing.setQuantity(newQty);
        } else {
            if (cart.getItems().size() >= 30) {
                throw ApiException.badRequest("Your cart is full. Please check out or remove some items.");
            }
            CartItem ci = new CartItem();
            ci.setCart(cart);
            ci.setMenuItem(item);
            ci.setQuantity(qty);
            ci.setNotes(notes);
            ci.setOptionIds(key.isEmpty() ? null : key);
            cart.getItems().add(ci);
        }
        cart.setUpdatedAt(clock.instant());
        return toDto(cart);
    }

    @Transactional
    public CartDto update(User customer, Long lineId, UpdateItem req) {
        Cart cart = cartFor(customer);
        CartItem line = findLine(cart, lineId);
        int qty = req.quantity() == null ? line.getQuantity() : req.quantity();
        String notes = req.notes() == null ? line.getNotes() : clean(req.notes());
        PricingService.checkQuantityAndNotes(qty, notes);
        line.setQuantity(qty);
        line.setNotes(notes);
        cart.setUpdatedAt(clock.instant());
        return toDto(cart);
    }

    @Transactional
    public CartDto remove(User customer, Long lineId) {
        Cart cart = cartFor(customer);
        cart.getItems().remove(findLine(cart, lineId));
        cart.setUpdatedAt(clock.instant());
        return toDto(cart);
    }

    @Transactional
    public CartDto clear(User customer) {
        Cart cart = cartFor(customer);
        cart.getItems().clear();
        cart.setPromoCode(null);
        cart.setUpdatedAt(clock.instant());
        return toDto(cart);
    }

    @Transactional
    public CartDto setFulfilment(User customer, Fulfilment req) {
        if (req.fulfilment() == null) {
            throw ApiException.field("fulfilment", "Choose dine-in, pickup or delivery.");
        }
        Cart cart = cartFor(customer);
        cart.setFulfilment(req.fulfilment());
        if (req.deliveryAddress() != null) {
            String addr = clean(req.deliveryAddress());
            if (addr != null && addr.length() > 250) {
                throw ApiException.field("deliveryAddress", "Address must be 250 characters or fewer.");
            }
            cart.setDeliveryAddress(addr);
        }
        if (req.tableLabel() != null) {
            String label = clean(req.tableLabel());
            if (label != null) {
                label = tables.findByLabelIgnoreCase(label).map(t -> t.getLabel())
                        .orElseThrow(() -> ApiException.field("tableLabel", "Enter the table number shown on your table (e.g. T4)."));
            }
            cart.setTableLabel(label);
        }
        cart.setUpdatedAt(clock.instant());
        return toDto(cart);
    }

    @Transactional
    public CartDto applyPromo(User customer, String code) {
        Cart cart = cartFor(customer);
        if (code == null || code.isBlank()) {
            cart.setPromoCode(null);
            return toDto(cart);
        }
        Totals t = pricing.totals(subtotal(priceLines(cart, false)), cart.getFulfilment(), code, settings.get(),
                LocalDate.now(clock));
        if (!t.promoApplied()) {
            throw ApiException.field("promoCode", t.promoMessage());
        }
        cart.setPromoCode(t.promoCode());
        cart.setUpdatedAt(clock.instant());
        return toDto(cart);
    }

    /** Prices every line. With {@code strict}, any problem aborts (used by checkout). */
    public List<PricedLine> priceLines(Cart cart, boolean strict) {
        List<PricedLine> lines = new ArrayList<>();
        for (CartItem ci : cart.getItems()) {
            try {
                List<ModifierOption> opts = pricing.resolveOptions(ci.getMenuItem(), ci.optionIdList());
                String reason = menuService.unavailableReason(ci.getMenuItem(), ci.getQuantity(), opts);
                if (reason != null) {
                    if (strict) {
                        throw ApiException.conflict(ci.getMenuItem().getName() + " is unavailable (" + reason.toLowerCase()
                                + "). Please remove it or change the quantity.");
                    }
                    continue;
                }
                BigDecimal unit = pricing.unitPrice(ci.getMenuItem(), opts);
                lines.add(new PricedLine(ci.getMenuItem(), opts, ci.getQuantity(), ci.getNotes(), unit,
                        Money.of(unit.multiply(BigDecimal.valueOf(ci.getQuantity())))));
            } catch (ApiException ex) {
                if (strict) {
                    throw ex;
                }
            }
        }
        return lines;
    }

    public static BigDecimal subtotal(List<PricedLine> lines) {
        return lines.stream().map(PricedLine::lineTotal).reduce(Money.ZERO, BigDecimal::add);
    }

    public CartDto toDto(Cart cart) {
        RestaurantSettings s = settings.get();
        List<CartLine> lines = new ArrayList<>();
        List<String> issues = new ArrayList<>();
        BigDecimal subtotal = Money.ZERO;
        int count = 0;
        for (CartItem ci : cart.getItems()) {
            MenuItem item = ci.getMenuItem();
            String issue = null;
            BigDecimal unit = item.getPrice();
            String optionsText = "";
            try {
                List<ModifierOption> opts = pricing.resolveOptions(item, ci.optionIdList());
                unit = pricing.unitPrice(item, opts);
                optionsText = PricingService.describe(opts);
                issue = menuService.unavailableReason(item, ci.getQuantity(), opts);
            } catch (ApiException ex) {
                issue = "Options changed - please remove and add again";
            }
            BigDecimal lineTotal = Money.of(unit.multiply(BigDecimal.valueOf(ci.getQuantity())));
            if (issue == null) {
                subtotal = subtotal.add(lineTotal);
                count += ci.getQuantity();
            } else {
                issues.add(item.getName() + ": " + issue);
            }
            lines.add(new CartLine(ci.getId(), item.getId(), item.getName(), item.getEmoji(), ci.getQuantity(),
                    ci.getNotes(), optionsText, ci.optionIdList(), unit, lineTotal, issue == null, issue));
        }
        Totals t = pricing.totals(subtotal, cart.getFulfilment(), cart.getPromoCode(), s, LocalDate.now(clock));
        if (cart.getItems().isEmpty()) {
            issues.add("Your cart is empty.");
        }
        if (cart.getFulfilment() == FulfilmentType.DELIVERY) {
            if (cart.getDeliveryAddress() == null) {
                issues.add("Enter a delivery address.");
            }
            if (subtotal.compareTo(s.getMinDeliverySubtotal()) < 0 && !cart.getItems().isEmpty()) {
                issues.add("Delivery orders need a subtotal of at least $" + s.getMinDeliverySubtotal() + ".");
            }
        }
        if (cart.getFulfilment() == FulfilmentType.DINE_IN && cart.getTableLabel() == null) {
            issues.add("Enter your table number for dine-in.");
        }
        if (!s.isAcceptingOnlineOrders()) {
            issues.add("The restaurant is not accepting online orders right now.");
        }
        return new CartDto(lines, count, cart.getFulfilment(), cart.getDeliveryAddress(), cart.getTableLabel(),
                t.promoCode(), t.promoMessage(), t.promoApplied(), t.subtotal(), t.discount(), t.deliveryFee(),
                t.tax(), t.total(), s.getTaxRate().multiply(BigDecimal.valueOf(100)).stripTrailingZeros(),
                issues, issues.isEmpty());
    }

    private static CartItem findLine(Cart cart, Long lineId) {
        return cart.getItems().stream().filter(ci -> ci.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("That item is no longer in your cart."));
    }

    private static String clean(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String nullIfEmpty(String s) {
        return s == null || s.isEmpty() ? null : s;
    }
}
