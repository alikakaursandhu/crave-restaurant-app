package ca.tru.crave.notification;

import ca.tru.crave.common.ApiException;
import ca.tru.crave.user.CurrentUser;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationRepository repository;
    private final CurrentUser currentUser;

    public NotificationController(NotificationRepository repository, CurrentUser currentUser) {
        this.repository = repository;
        this.currentUser = currentUser;
    }

    public record NotificationDto(Long id, String title, String message, String link, boolean read, Instant createdAt) {
        static NotificationDto from(Notification n) {
            return new NotificationDto(n.getId(), n.getTitle(), n.getMessage(), n.getLink(), n.isRead(), n.getCreatedAt());
        }
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Map<String, Object> list() {
        Long userId = currentUser.principal().getId();
        List<NotificationDto> items = repository.findByRecipientIdOrderByCreatedAtDesc(userId, PageRequest.of(0, 40))
                .stream().map(NotificationDto::from).toList();
        return Map.of("items", items, "unread", repository.countByRecipientIdAndReadFalse(userId));
    }

    @GetMapping("/unread-count")
    @Transactional(readOnly = true)
    public Map<String, Object> unread() {
        return Map.of("unread", repository.countByRecipientIdAndReadFalse(currentUser.principal().getId()));
    }

    @PostMapping("/{id}/read")
    @Transactional
    public Map<String, Object> markRead(@PathVariable Long id) {
        Notification n = repository.findById(id)
                .filter(x -> x.getRecipient().getId().equals(currentUser.principal().getId()))
                .orElseThrow(() -> ApiException.notFound("Notification not found."));
        n.setRead(true);
        return Map.of("ok", true);
    }

    @PostMapping("/read-all")
    @Transactional
    public Map<String, Object> markAllRead() {
        return Map.of("updated", repository.markAllRead(currentUser.principal().getId()));
    }
}
