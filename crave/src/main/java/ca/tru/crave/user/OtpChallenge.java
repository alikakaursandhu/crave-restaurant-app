package ca.tru.crave.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/**
 * Manager two-step sign-in (Manager FR 1): a 6-digit code that is valid for at most
 * 3 minutes and is burned after 3 failed attempts. Only a hash of the code is stored.
 */
@Entity
@Table(name = "otp_challenges")
@Getter
@Setter
public class OtpChallenge {

    public static final int MAX_ATTEMPTS = 3;
    public static final int VALID_SECONDS = 180;

    @Id
    @Column(length = 36)
    private String id;

    @ManyToOne(optional = false)
    private User user;

    @Column(nullable = false, length = 100)
    private String codeHash;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private int attempts;

    @Column(nullable = false)
    private boolean used;

    public boolean isUsable(Instant now) {
        return !used && attempts < MAX_ATTEMPTS && now.isBefore(expiresAt);
    }
}
