package ca.tru.crave.order;

import ca.tru.crave.audit.AuditService;
import ca.tru.crave.cart.Cart;
import ca.tru.crave.cart.CartItem;
import ca.tru.crave.cart.CartRepository;
import ca.tru.crave.cart.CartService;
import ca.tru.crave.cart.CartService.PricedLine;
import ca.tru.crave.cart.PricingService;
import ca.tru.crave.cart.PricingService.Totals;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.common.Money;
import ca.tru.crave.common.PageDto;
import ca.tru.crave.inventory.IngredientRepository;
import ca.tru.crave.inventory.InventoryService;
import ca.tru.crave.menu.MenuItem;
import ca.tru.crave.menu.MenuItemRepository;
import ca.tru.crave.menu.MenuItemStatus;
import ca.tru.crave.menu.MenuService;
import ca.tru.crave.menu.ModifierOption;
import ca.tru.crave.notification.NotificationService;
import ca.tru.crave.order.OrderDtos.CheckoutRequest;
import ca.tru.crave.order.OrderDtos.OrderDto;
import ca.tru.crave.order.OrderDtos.ReorderResult;
import ca.tru.crave.order.OrderDtos.RiderLoad;
import ca.tru.crave.order.OrderDtos.StaffOrderLine;
import ca.tru.crave.order.OrderDtos.StaffOrderRequest;
import ca.tru.crave.order.OrderDtos.StatusChange;
import ca.tru.crave.order.OrderDtos.View;
import ca.tru.crave.order.PaymentEnums.OrderSource;
import ca.tru.crave.order.PaymentEnums.PaymentMethod;
import ca.tru.crave.order.PaymentEnums.PaymentStatus;
import ca.tru.crave.order.SimulatedPaymentGateway.ChargeResult;
import ca.tru.crave.reservation.RestaurantTableRepository;
import ca.tru.crave.settings.RestaurantSettings;
import ca.tru.crave.settings.SettingsService;
import ca.tru.crave.staff.StaffService;
import ca.tru.crave.user.PasswordRules;
import ca.tru.crave.user.Role;
import ca.tru.crave.user.User;
import ca.tru.crave.user.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ordering workflow shared by customers, service staff, kitchen, riders and managers
 * (Customer FR 6, 7, 9; Staff/Kitchen/Delivery mock-ups; Manager FR 4).
 */
@Service
public class OrderService {

    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final CartRepository carts;
    private final CartService cartService;
    private final PricingService pricing;
    private final MenuItemRepository menuItems;
    private final MenuService menuService;
    private final InventoryService inventory;
    private final IngredientRepository ingredients;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final SimulatedPaymentGateway gateway;
    private final UserRepository users;
    private final StaffService staffService;
    private final RestaurantTableRepository tables;
    private final OrderMapper mapper;
    private final AuditService audit;
    private final Clock clock;

    public OrderService(OrderRepository orders, PaymentRepository payments, CartRepository carts,
                        CartService cartService, PricingService pricing, MenuItemRepository menuItems,
                        MenuService menuService, InventoryService inventory, IngredientRepository ingredients,
                        SettingsService settings, NotificationService notifications, SimulatedPaymentGateway gateway,
                        UserRepository users, StaffService staffService, RestaurantTableRepository tables,
                        OrderMapper mapper, AuditService audit, Clock clock) {
        this.orders = orders;
        this.payments = payments;
        this.carts = carts;
        this.cartService = cartService;
        this.pricing = pricing;
        this.menuItems = menuItems;
        this.menuService = menuService;
        this.inventory = inventory;
        this.ingredients = ingredients;
        this.settings = settings;
        this.notifications = notifications;
        this.gateway = gateway;
        this.users = users;
        this.staffService = staffService;
        this.tables = tables;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    // =================================================================== checkout

    /**
     * Customer FR 6. Validates the cart, recalculates totals, holds stock, charges the (simulated) card
     * and creates exactly one order per submission. If payment fails the whole transaction is rolled back:
     * no order is created, stock holds are released and the cart is left untouched.
     */
    @Transactional
    public OrderDto checkout(User customer, CheckoutRequest req) {
        if (req.idempotencyKey() == null || req.idempotencyKey().isBlank() || req.idempotencyKey().length() > 64) {
            throw ApiException.badRequest("Missing checkout reference. Please refresh and try again.");
        }
        cartService.cartFor(customer);
        Cart cart = carts.lockByCustomerId(customer.getId()).orElseThrow();
        var replay = orders.findByIdempotencyKey(req.idempotencyKey());
        if (replay.isPresent()) {
            CustomerOrder existing = replay.get();
            if (existing.getCustomer() == null || !existing.getCustomer().getId().equals(customer.getId())) {
                throw ApiException.conflict("This checkout reference has already been used.");
            }
            return mapper.toDto(existing, View.CUSTOMER); // duplicate submission -> same order
        }

        RestaurantSettings s = settings.get();
        if (!s.isAcceptingOnlineOrders()) {
            throw ApiException.conflict("The restaurant is not accepting online orders right now.");
        }
        if (cart.getItems().isEmpty()) {
            throw ApiException.badRequest("Your shopping cart is empty.");
        }
        List<PricedLine> lines = cartService.priceLines(cart, true);
        Totals totals = pricing.totals(CartService.subtotal(lines), cart.getFulfilment(), cart.getPromoCode(), s,
                LocalDate.now(clock));
        if (cart.getPromoCode() != null && !totals.promoApplied()) {
            throw ApiException.field("promoCode", totals.promoMessage() + " Remove the code to continue.");
        }
        switch (cart.getFulfilment()) {
            case DELIVERY -> {
                if (cart.getDeliveryAddress() == null || cart.getDeliveryAddress().length() < 8) {
                    throw ApiException.field("deliveryAddress", "Enter a complete delivery address.");
                }
                if (totals.subtotal().compareTo(s.getMinDeliverySubtotal()) < 0) {
                    throw ApiException.badRequest("Delivery orders need a subtotal of at least $" + s.getMinDeliverySubtotal() + ".");
                }
                if (req.paymentMethod() != PaymentMethod.CARD_ONLINE) {
                    throw ApiException.field("paymentMethod", "Delivery orders must be paid online by card.");
                }
            }
            case DINE_IN -> {
                if (cart.getTableLabel() == null) {
                    throw ApiException.field("tableLabel", "Enter your table number for dine-in.");
                }
            }
            case PICKUP -> {
            }
        }
        if (req.paymentMethod() != PaymentMethod.CARD_ONLINE && req.paymentMethod() != PaymentMethod.PAY_AT_RESTAURANT) {
            throw ApiException.field("paymentMethod", "Choose a payment method.");
        }
        String note = trimTo(req.customerNote(), 300);

        CustomerOrder order = newOrder(OrderSource.ONLINE, customer, customer.getFullName(), customer.getPhone(),
                cart.getFulfilment(), cart.getDeliveryAddress(), cart.getTableLabel(), lines, totals, s,
                req.paymentMethod(), req.idempotencyKey(), note);
        holdStock(order, lines, customer.getFullName());

        if (req.paymentMethod() == PaymentMethod.CARD_ONLINE) {
            ChargeResult result = gateway.charge(order.getTotal(), req.card());
            if (!result.approved()) {
                // Throwing rolls back the order and the stock holds; the cart is not modified.
                throw new ApiException(HttpStatus.PAYMENT_REQUIRED, result.declineReason()
                        + " Your cart has been kept - please try another card or pay at the restaurant.");
            }
            recordCharge(order, PaymentMethod.CARD_ONLINE, result.last4(), result.reference(), customer.getFullName());
        }

        addEvent(order, OrderStatus.PLACED, "Order placed online", customer);
        if (s.isAutoConfirmOrders()) {
            confirm(order, null, "Auto-confirmed");
        }
        cart.getItems().clear();
        cart.setPromoCode(null);
        cart.setUpdatedAt(clock.instant());

        notifyPlaced(order);
        return mapper.toDto(order, View.CUSTOMER);
    }

    /** Service staff enter an order for a walk-in or phone customer. */
    @Transactional
    public OrderDto staffCreate(User staff, StaffOrderRequest req) {
        if (req.idempotencyKey() != null) {
            var replay = orders.findByIdempotencyKey(req.idempotencyKey());
            if (replay.isPresent()) {
                return mapper.toDto(replay.get(), View.STAFF);
            }
        }
        if (req.items() == null || req.items().isEmpty()) {
            throw ApiException.badRequest("Add at least one item.");
        }
        if (req.fulfilment() == null || req.fulfilment() == FulfilmentType.DELIVERY) {
            throw ApiException.field("fulfilment", "Staff orders are dine-in or pickup.");
        }
        String table = null;
        if (req.fulfilment() == FulfilmentType.DINE_IN) {
            if (req.tableLabel() == null || req.tableLabel().isBlank()) {
                throw ApiException.field("tableLabel", "Choose a table for dine-in orders.");
            }
            table = tables.findByLabelIgnoreCase(req.tableLabel().trim()).map(t -> t.getLabel())
                    .orElseThrow(() -> ApiException.field("tableLabel", "Unknown table."));
        }
        String name = req.customerName() == null || req.customerName().isBlank()
                ? (table != null ? "Table " + table : "Walk-in") : req.customerName().trim();
        String phone = req.customerPhone() == null || req.customerPhone().isBlank() ? null
                : PasswordRules.normalizePhone("customerPhone", req.customerPhone());
        PaymentMethod method = req.paymentMethod() == null ? PaymentMethod.PAY_AT_RESTAURANT : req.paymentMethod();
        if (method == PaymentMethod.CARD_ONLINE) {
            throw ApiException.field("paymentMethod", "Use cash, card terminal or pay later.");
        }

        List<PricedLine> lines = new ArrayList<>();
        for (StaffOrderLine l : req.items()) {
            int qty = l.quantity() == null ? 1 : l.quantity();
            PricingService.checkQuantityAndNotes(qty, l.notes());
            MenuItem item = menuItems.findById(l.menuItemId())
                    .orElseThrow(() -> ApiException.notFound("Menu item not found."));
            List<ModifierOption> opts = pricing.resolveOptions(item, l.optionIds());
            String reason = menuService.unavailableReason(item, qty, opts);
            if (reason != null) {
                throw ApiException.conflict(item.getName() + " is unavailable (" + reason.toLowerCase() + ").");
            }
            BigDecimal unit = pricing.unitPrice(item, opts);
            lines.add(new PricedLine(item, opts, qty, trimTo(l.notes(), 200), unit,
                    Money.of(unit.multiply(BigDecimal.valueOf(qty)))));
        }
        RestaurantSettings s = settings.get();
        Totals totals = pricing.totals(CartService.subtotal(lines), req.fulfilment(), null, s, LocalDate.now(clock));
        CustomerOrder order = newOrder(OrderSource.STAFF, null, name, phone, req.fulfilment(), null, table, lines,
                totals, s, method == PaymentMethod.PAY_AT_RESTAURANT ? PaymentMethod.PAY_AT_RESTAURANT : method,
                req.idempotencyKey(), trimTo(req.customerNote(), 300));
        holdStock(order, lines, staff.getFullName());
        if (method == PaymentMethod.CASH || method == PaymentMethod.CARD_TERMINAL) {
            recordCharge(order, method, null, "POS-" + order.getId(), staff.getFullName());
        }
        addEvent(order, OrderStatus.PLACED, "Entered by staff", staff);
        confirm(order, staff, "Confirmed at entry");
        notifyPlaced(order);
        return mapper.toDto(order, View.STAFF);
    }

    private CustomerOrder newOrder(OrderSource source, User customer, String name, String phone, FulfilmentType type,
                                   String address, String table, List<PricedLine> lines, Totals totals,
                                   RestaurantSettings s, PaymentMethod method, String key, String note) {
        Instant now = clock.instant();
        CustomerOrder o = new CustomerOrder();
        o.setOrderNumber("TMP-" + UUID.randomUUID().toString().substring(0, 12));
        o.setIdempotencyKey(key);
        o.setSource(source);
        o.setCustomer(customer);
        o.setCustomerName(name);
        o.setCustomerPhone(phone);
        o.setFulfilment(type);
        o.setDeliveryAddress(type == FulfilmentType.DELIVERY ? address : null);
        o.setTableLabel(type == FulfilmentType.DINE_IN ? table : null);
        o.setStatus(OrderStatus.PLACED);
        o.setSubtotal(totals.subtotal());
        o.setDiscount(totals.discount());
        o.setDeliveryFee(totals.deliveryFee());
        o.setTax(totals.tax());
        o.setTotal(totals.total());
        o.setTaxRate(s.getTaxRate());
        o.setPromoCode(totals.promoApplied() ? totals.promoCode() : null);
        o.setPaymentMethod(method);
        o.setPaymentStatus(PaymentStatus.UNPAID);
        o.setCustomerNote(note);
        o.setPlacedAt(now);
        o.setUpdatedAt(now);
        o.setEstimatedReadyAt(now.plus(Duration.ofMinutes(s.getEstimatedPrepMinutes())));
        for (PricedLine l : lines) {
            OrderItem oi = new OrderItem();
            oi.setOrder(o);
            oi.setMenuItemId(l.item().getId());
            oi.setItemName(l.item().getName());
            oi.setEmoji(l.item().getEmoji());
            oi.setUnitPrice(l.unitPrice());
            oi.setQuantity(l.quantity());
            oi.setModifiersText(PricingService.describe(l.options()));
            oi.setOptionIds(l.options().stream().map(op -> String.valueOf(op.getId())).collect(Collectors.joining(",")));
            oi.setNotes(l.notes());
            oi.setAllergens(l.item().getAllergens());
            oi.setLineTotal(l.lineTotal());
            o.getItems().add(oi);
        }
        orders.saveAndFlush(o);
        o.setOrderNumber("CRV-" + (1000 + o.getId()));
        return o;
    }

    private void holdStock(CustomerOrder order, List<PricedLine> lines, String actor) {
        Map<Long, BigDecimal> needs = new HashMap<>();
        for (PricedLine l : lines) {
            MenuService.ingredientNeeds(l.item(), l.quantity(), l.options())
                    .forEach((k, v) -> needs.merge(k, v, BigDecimal::add));
        }
        inventory.hold(needs, order.getId(), actor);
        needs.forEach((ingredientId, qty) ->
                order.getHolds().add(new OrderIngredientHold(order, ingredients.getReferenceById(ingredientId), qty)));
    }

    private void recordCharge(CustomerOrder order, PaymentMethod method, String last4, String ref, String by) {
        Payment p = new Payment();
        p.setOrder(order);
        p.setKind(Payment.Kind.CHARGE);
        p.setMethod(method);
        p.setAmount(order.getTotal());
        p.setCardLast4(last4);
        p.setReference(ref);
        p.setProcessedBy(by);
        p.setCreatedAt(clock.instant());
        payments.save(p);
        order.setPaymentStatus(PaymentStatus.PAID);
        if (order.getPaymentMethod() == PaymentMethod.PAY_AT_RESTAURANT) {
            order.setPaymentMethod(method);
        }
    }

    private void notifyPlaced(CustomerOrder o) {
        if (o.getCustomer() != null) {
            notifications.notifyUser(o.getCustomer(), "order:" + o.getId() + ":PLACED", "Order placed",
                    "We've received order " + o.getOrderNumber() + ". We'll let you know when it's confirmed.",
                    "#/orders/" + o.getId());
        }
        if (o.getStatus() == OrderStatus.PLACED) {
            notifications.notifyRole(Role.SERVICE, "order:" + o.getId() + ":NEW", "New order " + o.getOrderNumber(),
                    o.getCustomerName() + " - " + label(o.getFulfilment()) + ", $" + o.getTotal() + ". Please confirm.",
                    "#/staff/orders");
        }
    }

    // =================================================================== reading

    @Transactional(readOnly = true)
    public PageDto<OrderDto> myOrders(User customer, int page, int size) {
        var result = orders.findByCustomerIdOrderByPlacedAtDesc(customer.getId(),
                PageRequest.of(Math.max(0, page), PageDto.clampSize(size, 10)));
        return PageDto.of(result, o -> mapper.toDto(o, View.CUSTOMER));
    }

    @Transactional(readOnly = true)
    public List<OrderDto> myActiveOrders(User customer) {
        return orders.findByCustomerIdAndStatusInOrderByPlacedAtDesc(customer.getId(), OrderStatus.ACTIVE).stream()
                .map(o -> mapper.toDto(o, View.CUSTOMER)).toList();
    }

    /** Ownership is checked; another customer's order is reported as unavailable (no data leak). */
    @Transactional(readOnly = true)
    public OrderDto myOrder(User customer, Long id) {
        return mapper.toDto(ownedBy(customer, id), View.CUSTOMER);
    }

    private CustomerOrder ownedBy(User customer, Long id) {
        return orders.findById(id)
                .filter(o -> o.getCustomer() != null && o.getCustomer().getId().equals(customer.getId()))
                .orElseThrow(() -> ApiException.notFound("Order information is unavailable."));
    }

    @Transactional(readOnly = true)
    public OrderDto staffView(User staff, Long id) {
        CustomerOrder o = orders.findById(id).orElseThrow(() -> ApiException.notFound("Order not found."));
        return switch (staff.getRole()) {
            case KITCHEN -> mapper.toDto(o, View.KITCHEN);
            case RIDER -> {
                if (o.getRider() == null || !o.getRider().getId().equals(staff.getId())) {
                    throw ApiException.forbidden();
                }
                yield mapper.toDto(o, View.RIDER);
            }
            default -> mapper.toDto(o, View.STAFF);
        };
    }

    @Transactional(readOnly = true)
    public List<OrderDto> serviceBoard(String scope) {
        List<CustomerOrder> list = new ArrayList<>(orders.findByStatusInOrderByPlacedAtAsc(OrderStatus.ACTIVE));
        if ("recent".equals(scope)) {
            list = orders.findFinishedSince(clock.instant().minus(Duration.ofHours(12)));
        }
        return list.stream().map(o -> mapper.toDto(o, View.STAFF)).toList();
    }

    /** Kitchen queue sorted by urgency and then confirmation time. Payment and contact data are excluded. */
    @Transactional(readOnly = true)
    public List<OrderDto> kitchenTickets() {
        Instant readyCutoff = clock.instant().minus(Duration.ofHours(2));
        return orders.findByStatusInOrderByPlacedAtAsc(EnumSet.of(OrderStatus.CONFIRMED, OrderStatus.PREPARING,
                        OrderStatus.READY)).stream()
                .filter(o -> o.getStatus() != OrderStatus.READY || o.getReadyAt() == null || o.getReadyAt().isAfter(readyCutoff))
                .sorted(Comparator.comparing(CustomerOrder::isUrgent).reversed()
                        .thenComparing(o -> o.getConfirmedAt() == null ? o.getPlacedAt() : o.getConfirmedAt()))
                .map(o -> mapper.toDto(o, View.KITCHEN)).toList();
    }

    @Transactional(readOnly = true)
    public List<OrderDto> riderDeliveries(User rider) {
        List<OrderDto> active = orders.findByRiderIdAndStatusInOrderByPlacedAtAsc(rider.getId(),
                EnumSet.of(OrderStatus.READY, OrderStatus.OUT_FOR_DELIVERY)).stream()
                .map(o -> mapper.toDto(o, View.RIDER)).toList();
        List<OrderDto> done = orders.findByRiderIdAndCompletedAtAfterOrderByCompletedAtDesc(rider.getId(),
                clock.instant().minus(Duration.ofHours(12))).stream().map(o -> mapper.toDto(o, View.RIDER)).toList();
        List<OrderDto> all = new ArrayList<>(active);
        all.addAll(done);
        return all;
    }

    @Transactional(readOnly = true)
    public List<RiderLoad> riders() {
        int max = settings.get().getMaxActiveDeliveriesPerRider();
        return users.findByRoleAndActiveTrue(Role.RIDER).stream().map(r -> {
            long active = orders.countByRiderIdAndStatusIn(r.getId(), EnumSet.of(OrderStatus.READY, OrderStatus.OUT_FOR_DELIVERY));
            boolean clockedIn = staffService.isClockedIn(r.getId());
            return new RiderLoad(r.getId(), r.getFullName(), clockedIn, active, max, clockedIn && active < max);
        }).toList();
    }

    // =================================================================== status changes

    /**
     * Applies a status change after checking the actor's role, the allowed transition and that the
     * order has not changed since the actor last saw it (expectedStatus).
     */
    @Transactional
    public OrderDto changeStatus(User actor, Long orderId, StatusChange req) {
        CustomerOrder o = orders.findById(orderId).orElseThrow(() -> ApiException.notFound("Order not found."));
        OrderStatus target = req.status();
        if (target == null) {
            throw ApiException.badRequest("Choose a status.");
        }
        if (req.expectedStatus() != null && req.expectedStatus() != o.getStatus()) {
            throw ApiException.conflict("Order " + o.getOrderNumber() + " is now " + o.getStatus().label()
                    + ". Please check the current status before changing it.");
        }
        if (o.getStatus() == target) {
            return dtoFor(actor, o); // repeated click - nothing to do
        }
        checkRoleMayApply(actor, o, target);
        if (!o.getStatus().canMoveTo(target, o.getFulfilment())) {
            throw ApiException.conflict("Can't change order " + o.getOrderNumber() + " from "
                    + o.getStatus().label() + " to " + target.label() + ".");
        }
        String note = trimTo(req.note(), 200);
        switch (target) {
            case CONFIRMED -> confirm(o, actor, note);
            case PREPARING -> {
                o.setStatus(OrderStatus.PREPARING);
                o.setPrepStartedAt(clock.instant());
                addEvent(o, OrderStatus.PREPARING, note, actor);
                notifyCustomer(o, "PREPARING", "Your order is being prepared",
                        "The kitchen has started on " + o.getOrderNumber() + ".");
            }
            case READY -> markReady(o, actor, note);
            case OUT_FOR_DELIVERY -> {
                o.setStatus(OrderStatus.OUT_FOR_DELIVERY);
                o.setOutForDeliveryAt(clock.instant());
                addEvent(o, OrderStatus.OUT_FOR_DELIVERY, note, actor);
                notifyCustomer(o, "OUT_FOR_DELIVERY", "Out for delivery",
                        o.getRider().firstName() + " is on the way with " + o.getOrderNumber() + ".");
            }
            case DELIVERED, COLLECTED, SERVED -> complete(o, target, actor, note);
            case CANCELLED -> cancel(o, actor, note);
            default -> throw ApiException.badRequest("Unsupported status change.");
        }
        o.setUpdatedAt(clock.instant());
        orders.saveAndFlush(o); // version check happens here
        return dtoFor(actor, o);
    }

    private void checkRoleMayApply(User actor, CustomerOrder o, OrderStatus target) {
        Role role = actor.getRole();
        boolean ok = switch (target) {
            case CONFIRMED, COLLECTED, SERVED -> role == Role.SERVICE || role == Role.MANAGER;
            case PREPARING, READY -> role == Role.KITCHEN || role == Role.MANAGER;
            case OUT_FOR_DELIVERY, DELIVERED -> role == Role.RIDER && o.getRider() != null
                    && o.getRider().getId().equals(actor.getId());
            case CANCELLED -> role == Role.MANAGER
                    || (role == Role.SERVICE && EnumSet.of(OrderStatus.PLACED, OrderStatus.CONFIRMED).contains(o.getStatus()));
            default -> false;
        };
        if (!ok) {
            throw ApiException.forbidden();
        }
        if ((target == OrderStatus.COLLECTED || target == OrderStatus.SERVED) && o.getPaymentStatus() == PaymentStatus.UNPAID) {
            throw ApiException.conflict("Collect payment for " + o.getOrderNumber() + " before completing it.");
        }
        if (target == OrderStatus.OUT_FOR_DELIVERY && o.getStatus() != OrderStatus.READY) {
            throw ApiException.conflict("Orders can't be dispatched until they are Ready.");
        }
    }

    private void confirm(CustomerOrder o, User actor, String note) {
        o.setStatus(OrderStatus.CONFIRMED);
        o.setConfirmedAt(clock.instant());
        o.setEstimatedReadyAt(clock.instant().plus(Duration.ofMinutes(settings.get().getEstimatedPrepMinutes())));
        addEvent(o, OrderStatus.CONFIRMED, note, actor);
        notifyCustomer(o, "CONFIRMED", "Order confirmed", o.getOrderNumber() + " is confirmed and queued for the kitchen.");
        notifications.notifyRole(Role.KITCHEN, "order:" + o.getId() + ":TICKET", "New ticket " + o.getOrderNumber(),
                o.getItems().stream().mapToInt(OrderItem::getQuantity).sum() + " item(s) - " + label(o.getFulfilment()),
                "#/kitchen");
    }

    private void markReady(CustomerOrder o, User actor, String note) {
        o.setStatus(OrderStatus.READY);
        o.setReadyAt(clock.instant());
        addEvent(o, OrderStatus.READY, note, actor);
        String msg = switch (o.getFulfilment()) {
            case PICKUP -> o.getOrderNumber() + " is ready for pickup at the counter.";
            case DINE_IN -> o.getOrderNumber() + " is ready and on its way to your table.";
            case DELIVERY -> o.getOrderNumber() + " is ready and waiting for a rider.";
        };
        notifyCustomer(o, "READY", "Order ready", msg);
        notifications.notifyRole(Role.SERVICE, "order:" + o.getId() + ":READY", o.getOrderNumber() + " is ready",
                o.getFulfilment() == FulfilmentType.DELIVERY ? "Assign a rider for delivery." :
                        (o.getFulfilment() == FulfilmentType.DINE_IN ? "Serve to " + o.getTableLabel() + "." : "Hand over at the counter."),
                o.getFulfilment() == FulfilmentType.DELIVERY ? "#/staff/delivery" : "#/staff/orders");
    }

    private void complete(CustomerOrder o, OrderStatus target, User actor, String note) {
        o.setStatus(target);
        o.setCompletedAt(clock.instant());
        addEvent(o, target, note, actor);
        consumeStockOnce(o, actor);
        notifyCustomer(o, target.name(), "Order " + target.label().toLowerCase(),
                o.getOrderNumber() + " is complete. Enjoy! You can now leave a review.");
        if (target == OrderStatus.DELIVERED) {
            notifications.notifyRole(Role.SERVICE, "order:" + o.getId() + ":DELIVERED", o.getOrderNumber() + " delivered",
                    "Delivered by " + actor.getFullName() + ".", "#/staff/delivery");
        }
    }

    /** Manager FR 4: ingredients are deducted only once, guarded by the inventoryDeducted flag. */
    private void consumeStockOnce(CustomerOrder o, User actor) {
        if (o.isInventoryDeducted() || o.isHoldsReleased()) {
            return;
        }
        inventory.consume(holdMap(o), o.getId(), actor.getFullName());
        o.setInventoryDeducted(true);
    }

    private void cancel(CustomerOrder o, User actor, String reason) {
        if (actor.getRole() != Role.CUSTOMER && (reason == null || reason.isBlank())) {
            throw ApiException.field("note", "Enter a reason for cancelling.");
        }
        o.setStatus(OrderStatus.CANCELLED);
        o.setCancelledAt(clock.instant());
        o.setCancelReason(reason == null ? "Cancelled by customer" : reason);
        addEvent(o, OrderStatus.CANCELLED, o.getCancelReason(), actor);
        if (!o.isHoldsReleased() && !o.isInventoryDeducted()) {
            inventory.release(holdMap(o), o.getId(), actor.getFullName(), "Order cancelled");
            o.setHoldsReleased(true);
        }
        if (o.getPaymentStatus() == PaymentStatus.PAID || o.getPaymentStatus() == PaymentStatus.PARTIALLY_REFUNDED) {
            BigDecimal remaining = o.getTotal().subtract(o.getRefundedAmount());
            if (remaining.signum() > 0) {
                applyRefund(o, remaining, "Order cancelled", actor);
            }
        }
        notifyCustomer(o, "CANCELLED", "Order cancelled", o.getOrderNumber() + " was cancelled"
                + (actor.getRole() == Role.CUSTOMER ? "." : ": " + o.getCancelReason()));
        if (o.getRider() != null) {
            notifications.notifyUser(o.getRider(), "order:" + o.getId() + ":CANCELLED", "Delivery cancelled",
                    o.getOrderNumber() + " was cancelled. Do not pick it up.", "#/rider");
        }
        audit.record(actor, "ORDER_CANCELLED", o.getOrderNumber() + " - " + o.getCancelReason());
    }

    @Transactional
    public OrderDto customerCancel(User customer, Long id) {
        CustomerOrder o = ownedBy(customer, id);
        if (o.getStatus() != OrderStatus.PLACED) {
            throw ApiException.conflict("This order is already " + o.getStatus().label().toLowerCase()
                    + " and can't be cancelled online. Please contact the restaurant.");
        }
        cancel(o, customer, null);
        o.setUpdatedAt(clock.instant());
        orders.saveAndFlush(o);
        return mapper.toDto(o, View.CUSTOMER);
    }

    // =================================================================== delivery

    @Transactional
    public OrderDto assignRider(User staff, Long orderId, Long riderId) {
        CustomerOrder o = orders.findById(orderId).orElseThrow(() -> ApiException.notFound("Order not found."));
        if (o.getFulfilment() != FulfilmentType.DELIVERY) {
            throw ApiException.conflict("Only delivery orders can be assigned to a rider.");
        }
        if (o.getStatus() == OrderStatus.CANCELLED) {
            throw ApiException.conflict("Cancelled orders can't be assigned or dispatched.");
        }
        if (o.getStatus() != OrderStatus.READY) {
            throw ApiException.conflict("Orders can only be assigned once they are Ready (current: " + o.getStatus().label() + ").");
        }
        if (o.getDeliveryAddress() == null || o.getDeliveryAddress().length() < 8) {
            throw ApiException.conflict("This order has no valid delivery address.");
        }
        User rider = users.findById(riderId).filter(u -> u.getRole() == Role.RIDER)
                .orElseThrow(() -> ApiException.field("riderId", "Choose a rider."));
        if (o.getRider() != null && o.getRider().getId().equals(rider.getId())) {
            throw ApiException.conflict(rider.getFullName() + " is already assigned to " + o.getOrderNumber() + ".");
        }
        if (!rider.isActive() || !staffService.isClockedIn(rider.getId())) {
            throw ApiException.conflict(rider.getFullName() + " is not on shift (inactive or not clocked in).");
        }
        long load = orders.countByRiderIdAndStatusIn(rider.getId(), EnumSet.of(OrderStatus.READY, OrderStatus.OUT_FOR_DELIVERY));
        int max = settings.get().getMaxActiveDeliveriesPerRider();
        if (load >= max) {
            throw ApiException.conflict(rider.getFullName() + " is busy with " + load + " deliveries (limit " + max + ").");
        }
        User previous = o.getRider();
        o.setRider(rider);
        o.setUpdatedAt(clock.instant());
        o.getEvents().add(new OrderStatusEvent(o, o.getStatus(),
                (previous == null ? "Assigned to " : "Reassigned from " + previous.getFullName() + " to ") + rider.getFullName(),
                staff.getFullName(), staff.getRole().name(), clock.instant()));
        notifications.notifyUser(rider, "order:" + o.getId() + ":ASSIGNED:" + rider.getId(), "New delivery " + o.getOrderNumber(),
                "Pick up at the counter. Deliver to " + o.getDeliveryAddress() + ".", "#/rider");
        if (previous != null) {
            notifications.notifyUser(previous, "order:" + o.getId() + ":UNASSIGNED:" + previous.getId(),
                    "Delivery reassigned", o.getOrderNumber() + " was reassigned to another rider.", "#/rider");
        }
        notifyCustomer(o, "RIDER:" + rider.getId(), "Rider assigned", rider.firstName() + " will deliver your order.");
        orders.saveAndFlush(o);
        return mapper.toDto(o, View.STAFF);
    }

    /** A rider reports a failed delivery: the order returns to Ready, unassigned, and service staff are alerted. */
    @Transactional
    public OrderDto deliveryFailed(User rider, Long orderId, String reason) {
        CustomerOrder o = orders.findById(orderId)
                .filter(x -> x.getRider() != null && x.getRider().getId().equals(rider.getId()))
                .orElseThrow(ApiException::forbidden);
        if (o.getStatus() != OrderStatus.OUT_FOR_DELIVERY && o.getStatus() != OrderStatus.READY) {
            throw ApiException.conflict("This delivery is " + o.getStatus().label() + ".");
        }
        if (reason == null || reason.isBlank()) {
            throw ApiException.field("reason", "Enter a reason (e.g. customer not home).");
        }
        o.setStatus(OrderStatus.READY);
        o.setRider(null);
        o.setUpdatedAt(clock.instant());
        addEvent(o, OrderStatus.READY, "Delivery failed: " + reason.trim(), rider);
        notifications.notifyRole(Role.SERVICE, "order:" + o.getId() + ":FAILED:" + clock.millis(),
                "Delivery failed - " + o.getOrderNumber(), rider.getFullName() + ": " + reason.trim() + ". Reassign or contact the customer.",
                "#/staff/delivery");
        notifyCustomer(o, "FAILED:" + clock.millis(), "Delivery update",
                "We couldn't complete delivery of " + o.getOrderNumber() + ". The restaurant will contact you.");
        orders.saveAndFlush(o);
        return mapper.toDto(o, View.RIDER);
    }

    // =================================================================== payments & flags

    @Transactional
    public OrderDto collectPayment(User staff, Long orderId, PaymentMethod method) {
        CustomerOrder o = orders.findById(orderId).orElseThrow(() -> ApiException.notFound("Order not found."));
        if (o.getStatus() == OrderStatus.CANCELLED) {
            throw ApiException.conflict("This order was cancelled.");
        }
        if (o.getPaymentStatus() != PaymentStatus.UNPAID) {
            throw ApiException.conflict("Payment for " + o.getOrderNumber() + " has already been collected.");
        }
        if (method != PaymentMethod.CASH && method != PaymentMethod.CARD_TERMINAL) {
            throw ApiException.field("method", "Choose cash or card terminal.");
        }
        recordCharge(o, method, null, "POS-" + o.getId() + "-" + clock.millis() % 100000, staff.getFullName());
        o.setPaymentMethod(method);
        o.setUpdatedAt(clock.instant());
        audit.record(staff, "PAYMENT_COLLECTED", o.getOrderNumber() + " $" + o.getTotal() + " " + method);
        orders.saveAndFlush(o);
        return mapper.toDto(o, View.STAFF);
    }

    @Transactional
    public OrderDto setUrgent(User staff, Long orderId, boolean urgent) {
        CustomerOrder o = orders.findById(orderId).orElseThrow(() -> ApiException.notFound("Order not found."));
        if (o.getStatus().isFinal()) {
            throw ApiException.conflict("This order is already " + o.getStatus().label() + ".");
        }
        o.setUrgent(urgent);
        o.setUpdatedAt(clock.instant());
        orders.saveAndFlush(o);
        return dtoFor(staff, o);
    }

    /** Records a refund (called directly by managers or after a manager approves a staff request). */
    @Transactional
    public void applyRefund(CustomerOrder o, BigDecimal amount, String reason, User approver) {
        BigDecimal refundable = o.getTotal().subtract(o.getRefundedAmount());
        if (o.getPaymentStatus() == PaymentStatus.UNPAID) {
            throw ApiException.conflict("Nothing has been paid on " + o.getOrderNumber() + ".");
        }
        if (amount == null || amount.signum() <= 0 || amount.compareTo(refundable) > 0) {
            throw ApiException.field("amount", "Refund must be between $0.01 and $" + refundable + ".");
        }
        Payment p = new Payment();
        p.setOrder(o);
        p.setKind(Payment.Kind.REFUND);
        p.setMethod(o.getPaymentMethod());
        p.setAmount(Money.of(amount).negate());
        p.setReference("RF-" + o.getId() + "-" + (clock.millis() % 100000));
        p.setReason(reason);
        p.setProcessedBy(approver.getFullName());
        p.setCreatedAt(clock.instant());
        payments.save(p);
        o.setRefundedAmount(Money.of(o.getRefundedAmount().add(amount)));
        o.setPaymentStatus(o.getRefundedAmount().compareTo(o.getTotal()) >= 0 ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED);
        o.setUpdatedAt(clock.instant());
        notifyCustomer(o, "REFUND:" + p.getReference(), "Refund issued",
                "$" + Money.of(amount) + " was refunded on " + o.getOrderNumber() + ".");
        audit.record(approver, "REFUND_ISSUED", o.getOrderNumber() + " $" + Money.of(amount) + " - " + reason);
    }

    // =================================================================== reorder

    /** Customer FR 9: adds a past order's items to the cart at today's prices and reports anything unavailable. */
    @Transactional
    public ReorderResult reorder(User customer, Long orderId) {
        CustomerOrder past = ownedBy(customer, orderId);
        List<String> added = new ArrayList<>();
        List<String> unavailable = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        for (OrderItem oi : past.getItems()) {
            MenuItem item = oi.getMenuItemId() == null ? null : menuItems.findById(oi.getMenuItemId()).orElse(null);
            if (item == null || item.getStatus() == MenuItemStatus.ARCHIVED) {
                unavailable.add(oi.getItemName() + " (no longer on the menu)");
                continue;
            }
            List<Long> optionIds = oi.getOptionIds() == null || oi.getOptionIds().isBlank() ? List.of()
                    : java.util.Arrays.stream(oi.getOptionIds().split(",")).map(Long::valueOf).toList();
            try {
                cartService.add(customer, new CartService.AddItem(item.getId(), oi.getQuantity(), oi.getNotes(), optionIds));
                List<ModifierOption> opts = pricing.resolveOptions(item, optionIds);
                BigDecimal now = pricing.unitPrice(item, opts);
                if (now.compareTo(oi.getUnitPrice()) != 0) {
                    changed.add(item.getName() + ": $" + oi.getUnitPrice() + " -> $" + now);
                }
                added.add(oi.getQuantity() + "x " + item.getName());
            } catch (ApiException ex) {
                unavailable.add(oi.getItemName() + " (" + ex.getMessage() + ")");
            }
        }
        return new ReorderResult(added, unavailable, changed);
    }

    // =================================================================== helpers

    private OrderDto dtoFor(User actor, CustomerOrder o) {
        return mapper.toDto(o, switch (actor.getRole()) {
            case KITCHEN -> View.KITCHEN;
            case RIDER -> View.RIDER;
            case CUSTOMER -> View.CUSTOMER;
            default -> View.STAFF;
        });
    }

    private void addEvent(CustomerOrder o, OrderStatus status, String note, User actor) {
        o.getEvents().add(new OrderStatusEvent(o, status, note,
                actor == null ? "System" : actor.getFullName(), actor == null ? "SYSTEM" : actor.getRole().name(),
                clock.instant()));
    }

    private void notifyCustomer(CustomerOrder o, String event, String title, String message) {
        if (o.getCustomer() != null) {
            notifications.notifyUser(o.getCustomer(), "order:" + o.getId() + ":" + event, title, message,
                    "#/orders/" + o.getId());
        }
    }

    private static Map<Long, BigDecimal> holdMap(CustomerOrder o) {
        Map<Long, BigDecimal> map = new HashMap<>();
        o.getHolds().forEach(h -> map.merge(h.getIngredient().getId(), h.getQuantity(), BigDecimal::add));
        return map;
    }

    private static String label(FulfilmentType t) {
        return switch (t) {
            case DINE_IN -> "Dine-in";
            case PICKUP -> "Pickup";
            case DELIVERY -> "Delivery";
        };
    }

    private static String trimTo(String s, int max) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.trim();
        if (t.length() > max) {
            throw ApiException.badRequest("Notes must be " + max + " characters or fewer.");
        }
        return t;
    }
}
