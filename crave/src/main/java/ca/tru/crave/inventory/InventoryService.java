package ca.tru.crave.inventory;

import ca.tru.crave.audit.AuditService;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.inventory.InventoryTxn.Type;
import ca.tru.crave.notification.NotificationService;
import ca.tru.crave.user.Role;
import ca.tru.crave.user.User;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ingredient stock control (Manager FR 4). Stock moves through three states:
 * hold (order placed) -> consumed exactly once (order fulfilled) or released (payment failed / cancelled).
 */
@Service
public class InventoryService {

    private final IngredientRepository ingredients;
    private final InventoryTxnRepository txns;
    private final NotificationService notifications;
    private final AuditService audit;
    private final Clock clock;

    public InventoryService(IngredientRepository ingredients, InventoryTxnRepository txns,
                            NotificationService notifications, AuditService audit, Clock clock) {
        this.ingredients = ingredients;
        this.txns = txns;
        this.notifications = notifications;
        this.audit = audit;
        this.clock = clock;
    }

    /** Reserves stock for an order. Rows are locked so concurrent checkouts cannot oversell. */
    @Transactional
    public void hold(Map<Long, BigDecimal> needs, Long orderId, String actorName) {
        if (needs.isEmpty()) {
            return;
        }
        List<Ingredient> locked = ingredients.lockAll(needs.keySet());
        for (Ingredient ing : locked) {
            BigDecimal need = needs.get(ing.getId());
            if (!ing.isActive() || ing.available().compareTo(need) < 0) {
                throw ApiException.conflict("Sorry - we don't have enough " + ing.getName().toLowerCase()
                        + " left for this order. Please reduce the quantity or remove the affected item.");
            }
        }
        for (Ingredient ing : locked) {
            BigDecimal need = needs.get(ing.getId());
            ing.setReserved(ing.getReserved().add(need));
            txns.save(new InventoryTxn(ing, Type.HOLD, need, orderId, "Held for order", actorName, clock.instant()));
            checkLow(ing);
        }
    }

    /** Releases held stock back to available (cancelled order). */
    @Transactional
    public void release(Map<Long, BigDecimal> held, Long orderId, String actorName, String reason) {
        if (held.isEmpty()) {
            return;
        }
        for (Ingredient ing : ingredients.lockAll(held.keySet())) {
            BigDecimal qty = held.get(ing.getId());
            ing.setReserved(ing.getReserved().subtract(qty).max(BigDecimal.ZERO));
            txns.save(new InventoryTxn(ing, Type.RELEASE, qty, orderId, reason, actorName, clock.instant()));
        }
    }

    /** Converts holds into actual usage. Callers guarantee this runs once per order. */
    @Transactional
    public void consume(Map<Long, BigDecimal> held, Long orderId, String actorName) {
        if (held.isEmpty()) {
            return;
        }
        for (Ingredient ing : ingredients.lockAll(held.keySet())) {
            BigDecimal qty = held.get(ing.getId());
            ing.setReserved(ing.getReserved().subtract(qty).max(BigDecimal.ZERO));
            ing.setOnHand(ing.getOnHand().subtract(qty).max(BigDecimal.ZERO));
            txns.save(new InventoryTxn(ing, Type.CONSUMED, qty.negate(), orderId, "Used for fulfilled order",
                    actorName, clock.instant()));
            checkLow(ing);
        }
    }

    @Transactional
    public Ingredient receive(Long ingredientId, BigDecimal quantity, String note, User manager) {
        if (quantity == null || quantity.signum() <= 0) {
            throw ApiException.field("quantity", "Received quantity must be greater than zero.");
        }
        Ingredient ing = lockOne(ingredientId);
        ing.setOnHand(ing.getOnHand().add(quantity));
        txns.save(new InventoryTxn(ing, Type.RECEIPT, quantity, null,
                note == null || note.isBlank() ? "Stock received" : note.trim(), manager.getFullName(), clock.instant()));
        audit.record(manager, "STOCK_RECEIVED", ing.getName() + " +" + quantity.stripTrailingZeros().toPlainString() + " " + ing.getUnit());
        return ing;
    }

    /** Applies an approved adjustment (waste, spoilage, count correction). */
    @Transactional
    public Ingredient adjust(Long ingredientId, BigDecimal delta, String reason, User approver, String requestedBy) {
        if (delta == null || delta.signum() == 0) {
            throw ApiException.field("quantity", "Adjustment cannot be zero.");
        }
        if (reason == null || reason.isBlank()) {
            throw ApiException.field("reason", "A reason is required for stock adjustments.");
        }
        Ingredient ing = lockOne(ingredientId);
        BigDecimal newOnHand = ing.getOnHand().add(delta);
        if (newOnHand.signum() < 0) {
            throw ApiException.field("quantity", "Adjustment would make stock negative (on hand: "
                    + ing.getOnHand().stripTrailingZeros().toPlainString() + " " + ing.getUnit() + ").");
        }
        ing.setOnHand(newOnHand);
        String actor = requestedBy == null ? approver.getFullName() : requestedBy + " (approved by " + approver.getFullName() + ")";
        txns.save(new InventoryTxn(ing, Type.ADJUSTMENT, delta, null, reason.trim(), actor, clock.instant()));
        audit.record(approver, "STOCK_ADJUSTED", ing.getName() + " " + delta.stripTrailingZeros().toPlainString()
                + " " + ing.getUnit() + " - " + reason.trim());
        checkLow(ing);
        return ing;
    }

    private Ingredient lockOne(Long id) {
        List<Ingredient> list = ingredients.lockAll(List.of(id));
        if (list.isEmpty()) {
            throw ApiException.notFound("Ingredient not found.");
        }
        return list.get(0);
    }

    private void checkLow(Ingredient ing) {
        if (ing.isActive() && ing.isLow()) {
            notifications.notifyRole(Role.MANAGER, "lowstock:" + ing.getId() + ":" + LocalDate.now(clock),
                    ing.getName() + " is low",
                    ing.available().stripTrailingZeros().toPlainString() + " " + ing.getUnit()
                            + " available - reorder at " + ing.getLowStockThreshold().stripTrailingZeros().toPlainString()
                            + " " + ing.getUnit() + ".",
                    "#/manager/inventory");
        }
    }
}
