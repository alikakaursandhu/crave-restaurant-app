package ca.tru.crave.approval;

import ca.tru.crave.approval.ApprovalService.ApprovalDto;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.order.OrderRepository;
import ca.tru.crave.order.OrderService;
import ca.tru.crave.user.CurrentUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ApprovalController {

    private final ApprovalService approvals;
    private final OrderService orderService;
    private final OrderRepository orders;
    private final CurrentUser currentUser;

    public ApprovalController(ApprovalService approvals, OrderService orderService, OrderRepository orders,
                              CurrentUser currentUser) {
        this.approvals = approvals;
        this.orderService = orderService;
        this.orders = orders;
        this.currentUser = currentUser;
    }

    public record RefundRequest(Long orderId, BigDecimal amount, String reason) {
    }

    public record AdjustmentRequest(Long ingredientId, BigDecimal quantity, String reason) {
    }

    public record Decision(boolean approve, String note) {
    }

    @PostMapping("/api/staff/refund-requests")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    public ApprovalDto requestRefund(@RequestBody RefundRequest req) {
        return approvals.requestRefund(currentUser.get(), req.orderId(), req.amount(), req.reason());
    }

    @PostMapping("/api/staff/stock-adjustments")
    @PreAuthorize("hasAnyRole('SERVICE','KITCHEN','MANAGER')")
    public ApprovalDto requestAdjustment(@RequestBody AdjustmentRequest req) {
        return approvals.requestStockAdjustment(currentUser.get(), req.ingredientId(), req.quantity(), req.reason());
    }

    @GetMapping("/api/manager/approvals")
    public Map<String, List<ApprovalDto>> list() {
        return Map.of("pending", approvals.pending(), "decided", approvals.decided());
    }

    @PostMapping("/api/manager/approvals/{id}/decide")
    public ApprovalDto decide(@PathVariable Long id, @RequestBody Decision req) {
        return approvals.decide(currentUser.get(), id, req.approve(), req.note());
    }

    /** Managers can refund directly; the refund is still fully audited. */
    @PostMapping("/api/manager/refunds")
    @Transactional
    public Map<String, Object> refund(@RequestBody RefundRequest req) {
        if (req.reason() == null || req.reason().isBlank()) {
            throw ApiException.field("reason", "A reason is required.");
        }
        var order = orders.findById(req.orderId()).orElseThrow(() -> ApiException.notFound("Order not found."));
        orderService.applyRefund(order, req.amount(), req.reason().trim(), currentUser.get());
        return Map.of("message", "Refund issued.", "refundedAmount", order.getRefundedAmount(),
                "paymentStatus", order.getPaymentStatus());
    }
}
