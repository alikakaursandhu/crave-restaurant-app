package ca.tru.crave.review;

import ca.tru.crave.audit.AuditService;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.common.PageDto;
import ca.tru.crave.notification.NotificationService;
import ca.tru.crave.order.CustomerOrder;
import ca.tru.crave.order.OrderRepository;
import ca.tru.crave.order.OrderStatus;
import ca.tru.crave.user.CurrentUser;
import ca.tru.crave.user.Role;
import ca.tru.crave.user.User;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Customer reviews and manager replies (Common FR 2). */
@RestController
public class ReviewController {

    private final ReviewRepository reviews;
    private final OrderRepository orders;
    private final CurrentUser currentUser;
    private final NotificationService notifications;
    private final AuditService audit;
    private final Clock clock;

    public ReviewController(ReviewRepository reviews, OrderRepository orders, CurrentUser currentUser,
                            NotificationService notifications, AuditService audit, Clock clock) {
        this.reviews = reviews;
        this.orders = orders;
        this.currentUser = currentUser;
        this.notifications = notifications;
        this.audit = audit;
        this.clock = clock;
    }

    public record ReviewRequest(Integer rating, String comment) {
    }

    public record ReviewDto(Long id, String orderNumber, String customerName, int rating, String comment,
                            Instant createdAt, String managerReply, String repliedBy, Instant repliedAt) {
        static ReviewDto from(Review r, boolean fullName) {
            String name = r.getCustomer().getFullName();
            if (!fullName) {
                String[] parts = name.split(" ");
                name = parts.length > 1 ? parts[0] + " " + parts[parts.length - 1].charAt(0) + "." : parts[0];
            }
            return new ReviewDto(r.getId(), r.getOrder().getOrderNumber(), name, r.getRating(), r.getComment(),
                    r.getCreatedAt(), r.getManagerReply(), r.getRepliedBy(), r.getRepliedAt());
        }
    }

    @PostMapping("/api/orders/{orderId}/review")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public ReviewDto submit(@PathVariable Long orderId, @RequestBody ReviewRequest req) {
        User customer = currentUser.get();
        CustomerOrder order = orders.findById(orderId)
                .filter(o -> o.getCustomer() != null && o.getCustomer().getId().equals(customer.getId()))
                .orElseThrow(() -> ApiException.notFound("Order information is unavailable."));
        if (!OrderStatus.FULFILLED.contains(order.getStatus())) {
            throw ApiException.conflict("You can review an order once it has been completed.");
        }
        if (reviews.existsByOrderId(order.getId())) {
            throw ApiException.conflict("You have already reviewed this order.");
        }
        if (req.rating() == null || req.rating() < 1 || req.rating() > 5) {
            throw ApiException.field("rating", "Choose a rating from 1 to 5 stars.");
        }
        String comment = req.comment() == null || req.comment().isBlank() ? null : req.comment().trim();
        if (comment != null && comment.length() > 500) {
            throw ApiException.field("comment", "Comments must be 500 characters or fewer.");
        }
        Review r = new Review();
        r.setOrder(order);
        r.setCustomer(customer);
        r.setRating(req.rating());
        r.setComment(comment);
        r.setCreatedAt(clock.instant());
        reviews.save(r);
        notifications.notifyRole(Role.MANAGER, "review:" + r.getId(), "New " + r.getRating() + "-star review",
                customer.getFullName() + " reviewed " + order.getOrderNumber() + ".", "#/manager/reviews");
        return ReviewDto.from(r, true);
    }

    /** Public, recent reviews with privacy-friendly names. */
    @GetMapping("/api/public/reviews")
    @Transactional(readOnly = true)
    public Map<String, Object> publicReviews(@RequestParam(defaultValue = "0") int page) {
        var p = reviews.findAllByOrderByCreatedAtDesc(PageRequest.of(Math.max(0, page), 6));
        Double avg = reviews.averageRating();
        return Map.of("reviews", PageDto.of(p, r -> ReviewDto.from(r, false)),
                "average", avg == null ? 0 : Math.round(avg * 10) / 10.0, "count", p.getTotalElements());
    }

    @GetMapping("/api/manager/reviews")
    @Transactional(readOnly = true)
    public PageDto<ReviewDto> managerList(@RequestParam(defaultValue = "0") int page) {
        return PageDto.of(reviews.findAllByOrderByCreatedAtDesc(PageRequest.of(Math.max(0, page), 15)),
                r -> ReviewDto.from(r, true));
    }

    /** Managers can reply; they cannot change the customer's rating or text. */
    @PostMapping("/api/manager/reviews/{id}/reply")
    @Transactional
    public ReviewDto reply(@PathVariable Long id, @RequestBody Map<String, String> body) {
        User manager = currentUser.get();
        Review r = reviews.findById(id).orElseThrow(() -> ApiException.notFound("Review not found."));
        String reply = body.get("reply");
        if (reply == null || reply.isBlank() || reply.length() > 500) {
            throw ApiException.field("reply", "Write a reply of up to 500 characters.");
        }
        r.setManagerReply(reply.trim());
        r.setRepliedBy(manager.getFullName());
        r.setRepliedAt(clock.instant());
        notifications.notifyUser(r.getCustomer(), "review:" + r.getId() + ":reply:" + clock.millis(),
                "The restaurant replied to your review", reply.trim(), "#/orders/" + r.getOrder().getId());
        audit.record(manager, "REVIEW_REPLIED", r.getOrder().getOrderNumber());
        return ReviewDto.from(r, true);
    }
}
