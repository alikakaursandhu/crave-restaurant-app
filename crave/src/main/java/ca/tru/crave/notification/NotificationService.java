package ca.tru.crave.notification;

import ca.tru.crave.user.Role;
import ca.tru.crave.user.User;
import ca.tru.crave.user.UserRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates role- and activity-based notifications (Common FR 1).
 * Each event has a stable key (e.g. "order:42:READY"); a second attempt for
 * the same recipient and key is ignored, so duplicates are never created.
 */
@Service
public class NotificationService {

    private final NotificationRepository repository;
    private final UserRepository users;
    private final Clock clock;

    public NotificationService(NotificationRepository repository, UserRepository users, Clock clock) {
        this.repository = repository;
        this.users = users;
        this.clock = clock;
    }

    @Transactional
    public boolean notifyUser(User recipient, String eventKey, String title, String message, String link) {
        if (recipient == null || repository.existsByRecipientIdAndEventKey(recipient.getId(), eventKey)) {
            return false;
        }
        Notification n = new Notification();
        n.setRecipient(recipient);
        n.setEventKey(eventKey);
        n.setTitle(title);
        n.setMessage(message.length() > 500 ? message.substring(0, 500) : message);
        n.setLink(link);
        n.setCreatedAt(clock.instant());
        repository.save(n);
        return true;
    }

    @Transactional
    public int notifyRole(Role role, String eventKey, String title, String message, String link) {
        int created = 0;
        for (User user : users.findByRoleAndActiveTrue(role)) {
            if (notifyUser(user, eventKey, title, message, link)) {
                created++;
            }
        }
        return created;
    }
}
