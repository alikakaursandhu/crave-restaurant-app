package ca.tru.crave.support;

import ca.tru.crave.common.ApiException;
import ca.tru.crave.notification.NotificationService;
import ca.tru.crave.support.SupportTicket.Status;
import ca.tru.crave.user.CurrentUser;
import ca.tru.crave.user.Role;
import ca.tru.crave.user.User;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Help and support (Common FR 3): searchable FAQ for everyone, tickets with tracking numbers
 * for customers, and a support queue for managers. Customers only ever see their own tickets.
 */
@RestController
public class SupportController {

    private static final Set<String> CATEGORIES = Set.of("Order issue", "Payment", "Reservation", "Account", "Feedback", "Other");

    private final FaqRepository faqs;
    private final TicketRepository tickets;
    private final CurrentUser currentUser;
    private final NotificationService notifications;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public SupportController(FaqRepository faqs, TicketRepository tickets, CurrentUser currentUser,
                             NotificationService notifications, Clock clock) {
        this.faqs = faqs;
        this.tickets = tickets;
        this.currentUser = currentUser;
        this.notifications = notifications;
        this.clock = clock;
    }

    public record FaqDto(Long id, String category, String question, String answer) {
    }

    public record MessageDto(String authorName, boolean fromStaff, String body, Instant createdAt) {
    }

    public record TicketDto(Long id, String trackingNumber, String category, String subject, String orderNumber,
                            Status status, Instant createdAt, Instant updatedAt, String customerName,
                            String customerEmail, List<MessageDto> messages) {
        static TicketDto from(SupportTicket t, boolean staffView) {
            return new TicketDto(t.getId(), t.getTrackingNumber(), t.getCategory(), t.getSubject(), t.getOrderNumber(),
                    t.getStatus(), t.getCreatedAt(), t.getUpdatedAt(), t.getCustomer().getFullName(),
                    staffView ? t.getCustomer().getEmail() : null,
                    t.getMessages().stream().map(m -> new MessageDto(m.getAuthorName(), m.isFromStaff(), m.getBody(),
                            m.getCreatedAt())).toList());
        }
    }

    public record TicketRequest(String category, String subject, String orderNumber, String message) {
    }

    @GetMapping("/api/public/faq")
    @Transactional(readOnly = true)
    public List<FaqDto> faq(@RequestParam(required = false) String q) {
        String like = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase() + "%";
        return faqs.search(like).stream().map(f -> new FaqDto(f.getId(), f.getCategory(), f.getQuestion(), f.getAnswer())).toList();
    }

    @GetMapping("/api/support/tickets")
    @Transactional(readOnly = true)
    public List<TicketDto> mine() {
        return tickets.findByCustomerIdOrderByUpdatedAtDesc(currentUser.principal().getId()).stream()
                .map(t -> TicketDto.from(t, false)).toList();
    }

    @PostMapping("/api/support/tickets")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public TicketDto create(@RequestBody TicketRequest req) {
        User customer = currentUser.get();
        if (req.category() == null || !CATEGORIES.contains(req.category())) {
            throw ApiException.field("category", "Choose a topic.");
        }
        if (req.subject() == null || req.subject().isBlank() || req.subject().length() > 120) {
            throw ApiException.field("subject", "Enter a subject (up to 120 characters).");
        }
        if (req.message() == null || req.message().isBlank() || req.message().length() > 1000) {
            throw ApiException.field("message", "Describe the issue (up to 1000 characters).");
        }
        SupportTicket t = new SupportTicket();
        t.setTrackingNumber(newTrackingNumber());
        t.setCustomer(customer);
        t.setCategory(req.category());
        t.setSubject(req.subject().trim());
        t.setOrderNumber(req.orderNumber() == null || req.orderNumber().isBlank() ? null : req.orderNumber().trim().toUpperCase());
        t.setCreatedAt(clock.instant());
        t.setUpdatedAt(clock.instant());
        addMessage(t, customer.getFullName(), false, req.message().trim());
        tickets.save(t);
        notifications.notifyRole(Role.MANAGER, "ticket:" + t.getId() + ":NEW", "Support request " + t.getTrackingNumber(),
                t.getCategory() + ": " + t.getSubject(), "#/manager/support");
        return TicketDto.from(t, false);
    }

    @PostMapping("/api/support/tickets/{id}/messages")
    @Transactional
    public TicketDto customerReply(@PathVariable Long id, @RequestBody Map<String, String> body) {
        User customer = currentUser.get();
        SupportTicket t = tickets.findById(id)
                .filter(x -> x.getCustomer().getId().equals(customer.getId()))
                .orElseThrow(() -> ApiException.notFound("Support request not found."));
        String msg = requireMessage(body.get("message"));
        addMessage(t, customer.getFullName(), false, msg);
        if (t.getStatus() == Status.RESOLVED) {
            t.setStatus(Status.OPEN);
        }
        notifications.notifyRole(Role.MANAGER, "ticket:" + t.getId() + ":msg:" + clock.millis(),
                "Customer replied on " + t.getTrackingNumber(), msg, "#/manager/support");
        return TicketDto.from(t, false);
    }

    // ------------------------------------------------------------ manager queue

    @GetMapping("/api/manager/support")
    @Transactional(readOnly = true)
    public List<TicketDto> queue(@RequestParam(defaultValue = "open") String filter) {
        EnumSet<Status> statuses = "all".equals(filter) ? EnumSet.allOf(Status.class)
                : "resolved".equals(filter) ? EnumSet.of(Status.RESOLVED) : EnumSet.of(Status.OPEN, Status.IN_PROGRESS);
        return tickets.findByStatusInOrderByUpdatedAtDesc(statuses).stream().map(t -> TicketDto.from(t, true)).toList();
    }

    @PostMapping("/api/manager/support/{id}/reply")
    @Transactional
    public TicketDto managerReply(@PathVariable Long id, @RequestBody Map<String, String> body) {
        User manager = currentUser.get();
        SupportTicket t = tickets.findById(id).orElseThrow(() -> ApiException.notFound("Support request not found."));
        String msg = requireMessage(body.get("message"));
        addMessage(t, manager.getFullName() + " (Crave)", true, msg);
        String status = body.get("status");
        t.setStatus(status == null ? Status.IN_PROGRESS : Status.valueOf(status));
        notifications.notifyUser(t.getCustomer(), "ticket:" + t.getId() + ":reply:" + clock.millis(),
                "Reply on " + t.getTrackingNumber(), msg, "#/support");
        return TicketDto.from(t, true);
    }

    @PostMapping("/api/manager/support/{id}/status")
    @Transactional
    public TicketDto setStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        SupportTicket t = tickets.findById(id).orElseThrow(() -> ApiException.notFound("Support request not found."));
        t.setStatus(Status.valueOf(body.get("status")));
        t.setUpdatedAt(clock.instant());
        if (t.getStatus() == Status.RESOLVED) {
            notifications.notifyUser(t.getCustomer(), "ticket:" + t.getId() + ":RESOLVED:" + clock.millis(),
                    "Support request resolved", t.getTrackingNumber() + " - " + t.getSubject(), "#/support");
        }
        return TicketDto.from(t, true);
    }

    private void addMessage(SupportTicket t, String author, boolean staff, String body) {
        TicketMessage m = new TicketMessage();
        m.setTicket(t);
        m.setAuthorName(author);
        m.setFromStaff(staff);
        m.setBody(body);
        m.setCreatedAt(clock.instant());
        t.getMessages().add(m);
        t.setUpdatedAt(clock.instant());
    }

    private static String requireMessage(String msg) {
        if (msg == null || msg.isBlank() || msg.length() > 1000) {
            throw ApiException.field("message", "Write a message of up to 1000 characters.");
        }
        return msg.trim();
    }

    private String newTrackingNumber() {
        for (int i = 0; i < 20; i++) {
            String n = "SUP-" + (100000 + random.nextInt(900000));
            if (!tickets.existsByTrackingNumber(n)) {
                return n;
            }
        }
        throw new IllegalStateException("Could not allocate tracking number");
    }
}
