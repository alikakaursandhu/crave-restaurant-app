package ca.tru.crave.audit;

import ca.tru.crave.user.User;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private final AuditRepository repository;
    private final Clock clock;

    public AuditService(AuditRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public void record(User actor, String action, String details) {
        repository.save(new AuditEntry(actor.getFullName(), actor.getRole().name(), action, details, clock.instant()));
    }

    @Transactional
    public void recordSystem(String action, String details) {
        repository.save(new AuditEntry("System", "SYSTEM", action, details, clock.instant()));
    }
}
