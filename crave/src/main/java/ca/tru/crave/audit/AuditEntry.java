package ca.tru.crave.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Append-only audit record. There is intentionally no update or delete API,
 * so managers cannot bypass audit records (System roles table).
 */
@Entity
@Table(name = "audit_entries")
@Getter
@NoArgsConstructor
public class AuditEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String actorName;

    @Column(nullable = false, length = 20)
    private String actorRole;

    @Column(nullable = false, length = 60)
    private String action;

    @Column(length = 1000)
    private String details;

    @Column(nullable = false)
    private Instant createdAt;

    public AuditEntry(String actorName, String actorRole, String action, String details, Instant createdAt) {
        this.actorName = actorName;
        this.actorRole = actorRole;
        this.action = action;
        this.details = details == null ? null : details.substring(0, Math.min(details.length(), 1000));
        this.createdAt = createdAt;
    }
}
