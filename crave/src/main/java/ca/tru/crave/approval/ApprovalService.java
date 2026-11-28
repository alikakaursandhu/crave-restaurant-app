package ca.tru.crave.approval;

import ca.tru.crave.approval.ApprovalRequest.Status;
import ca.tru.crave.approval.ApprovalRequest.Type;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.common.Money;
import ca.tru.crave.inventory.Ingredient;
import ca.tru.crave.inventory.IngredientRepository;
import ca.tru.crave.inventory.InventoryService;
import ca.tru.crave.notification.NotificationService;
import ca.tru.crave.order.CustomerOrder;
import ca.tru.crave.order.OrderRepository;
import ca.tru.crave.order.OrderService;
import ca.tru.crave.order.PaymentEnums.PaymentStatus;
import ca.tru.crave.user.Role;
import ca.tru.crave.user.User;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApprovalService {

    private final ApprovalRepository approvals;
    private final OrderRepository orders;
    private final OrderService orderService;
    private final IngredientRepository ingredients;
    private final InventoryService inventory;
    private final NotificationService notifications;
    private final Clock clock;

    public ApprovalService(ApprovalRepository approvals, OrderRepository orders, OrderService orderService,
                           IngredientRepository ingredients, InventoryService inventory,
                           NotificationService notifications, Clock clock) {
        this.approvals = approvals;
        this.orders = orders;
        this.orderService = orderService;
        this.ingredients = ingredients;
        this.inventory = inventory;
        this.notifications = notifications;
        this.clock = clock;
    }

    public record ApprovalDto(Long id, Type type, Status status, String summary, String reason, BigDecimal amount,
                              Long orderId, Long ingredientId, String requestedBy, Instant createdAt,
                              String decidedBy, Instant decidedAt, String decisionNote) {
        static ApprovalDto from(ApprovalRequest a) {
            return new ApprovalDto(a.getId(), a.getType(), a.getStatus(), a.getSummary(), a.getReason(), a.getAmount(),
                    a.getOrderId(), a.getIngredientId(), a.getRequestedBy().getFullName(), a.getCreatedAt(),
                    a.getDecidedBy(), a.getDecidedAt(), a.getDecisionNote());
        }
    }

    @Transactional
    public ApprovalDto requestRefund(User staff, Long orderId, BigDecimal amount, String reason) {
        CustomerOrder o = orders.findById(orderId).orElseThrow(() -> ApiException.notFound("Order not found."));
        if (o.getPaymentStatus() == PaymentStatus.UNPAID || o.getPaymentStatus() == PaymentStatus.REFUNDED) {
            throw ApiException.conflict("There is nothing to refund on " + o.getOrderNumber() + ".");
        }
        BigDecimal refundable = o.getTotal().subtract(o.getRefundedAmount());
        if (amount == null || amount.signum() <= 0 || amount.compareTo(refundable) > 0) {
            throw ApiException.field("amount", "Refund must be between $0.01 and $" + refundable + ".");
        }
        requireReason(reason);
        ApprovalRequest a = base(staff, Type.REFUND, Money.of(amount), reason);
        a.setOrderId(o.getId());
        a.setSummary("Refund $" + Money.of(amount) + " on " + o.getOrderNumber() + " (" + o.getCustomerName() + ")");
        approvals.save(a);
        notifyManagers(a);
        return ApprovalDto.from(a);
    }

    @Transactional
    public ApprovalDto requestStockAdjustment(User staff, Long ingredientId, BigDecimal delta, String reason) {
        Ingredient ing = ingredients.findById(ingredientId).orElseThrow(() -> ApiException.notFound("Ingredient not found."));
        if (delta == null || delta.signum() == 0) {
            throw ApiException.field("quantity", "Enter a non-zero quantity (negative for waste or spoilage).");
        }
        requireReason(reason);
        ApprovalRequest a = base(staff, Type.STOCK_ADJUSTMENT, delta, reason);
        a.setIngredientId(ing.getId());
        a.setSummary("Adjust " + ing.getName() + " by " + delta.stripTrailingZeros().toPlainString() + " " + ing.getUnit());
        approvals.save(a);
        notifyManagers(a);
        return ApprovalDto.from(a);
    }

    @Transactional(readOnly = true)
    public List<ApprovalDto> pending() {
        return approvals.findByStatusOrderByCreatedAtAsc(Status.PENDING).stream().map(ApprovalDto::from).toList();
    }

    @Transactional(readOnly = true)
    public List<ApprovalDto> decided() {
        return approvals.findTop30ByStatusNotOrderByDecidedAtDesc(Status.PENDING).stream().map(ApprovalDto::from).toList();
    }

    @Transactional
    public ApprovalDto decide(User manager, Long id, boolean approve, String note) {
        ApprovalRequest a = approvals.findById(id).orElseThrow(() -> ApiException.notFound("Request not found."));
        if (a.getStatus() != Status.PENDING) {
            throw ApiException.conflict("This request was already " + a.getStatus().name().toLowerCase() + " by " + a.getDecidedBy() + ".");
        }
        if (approve) {
            if (a.getType() == Type.REFUND) {
                CustomerOrder o = orders.findById(a.getOrderId()).orElseThrow();
                orderService.applyRefund(o, a.getAmount().setScale(2, java.math.RoundingMode.HALF_UP), a.getReason(), manager);
            } else {
                inventory.adjust(a.getIngredientId(), a.getAmount(), a.getReason(), manager, a.getRequestedBy().getFullName());
            }
        } else if (note == null || note.isBlank()) {
            throw ApiException.field("note", "Give a short reason for rejecting.");
        }
        a.setStatus(approve ? Status.APPROVED : Status.REJECTED);
        a.setDecidedBy(manager.getFullName());
        a.setDecidedAt(clock.instant());
        a.setDecisionNote(note == null || note.isBlank() ? null : note.trim());
        notifications.notifyUser(a.getRequestedBy(), "approval:" + a.getId() + ":" + a.getStatus(),
                "Request " + a.getStatus().name().toLowerCase(), a.getSummary()
                        + (a.getDecisionNote() == null ? "" : " - " + a.getDecisionNote()), "#/staff");
        return ApprovalDto.from(a);
    }

    private ApprovalRequest base(User staff, Type type, BigDecimal amount, String reason) {
        ApprovalRequest a = new ApprovalRequest();
        a.setType(type);
        a.setAmount(amount);
        a.setReason(reason.trim());
        a.setRequestedBy(staff);
        a.setCreatedAt(clock.instant());
        return a;
    }

    private void notifyManagers(ApprovalRequest a) {
        notifications.notifyRole(Role.MANAGER, "approval:" + a.getId() + ":NEW",
                (a.getType() == Type.REFUND ? "Refund" : "Stock adjustment") + " approval",
                a.getSummary() + " - requested by " + a.getRequestedBy().getFullName() + ".", "#/manager/approvals");
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw ApiException.field("reason", "A reason is required.");
        }
        if (reason.length() > 200) {
            throw ApiException.field("reason", "Reason must be 200 characters or fewer.");
        }
    }
}
