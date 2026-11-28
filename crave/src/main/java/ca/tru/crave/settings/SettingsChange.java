package ca.tru.crave.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** History of every settings change with the manager's name and date/time (Manager FR 7). */
@Entity
@Table(name = "settings_changes")
@Getter
@NoArgsConstructor
public class SettingsChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 60)
    private String field;

    @Column(length = 200)
    private String oldValue;

    @Column(length = 200)
    private String newValue;

    @Column(nullable = false, length = 120)
    private String changedBy;

    @Column(nullable = false)
    private Instant changedAt;

    public SettingsChange(String field, String oldValue, String newValue, String changedBy, Instant changedAt) {
        this.field = field;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.changedBy = changedBy;
        this.changedAt = changedAt;
    }
}
