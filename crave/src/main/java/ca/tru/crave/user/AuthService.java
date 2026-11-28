package ca.tru.crave.user;

import ca.tru.crave.audit.AuditService;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.user.AuthDtos.LoginResponse;
import ca.tru.crave.user.AuthDtos.RegisterRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    static final int MAX_FAILED_LOGINS = 5;
    static final Duration LOCKOUT = Duration.ofMinutes(5);
    private static final String INVALID = "Email or password invalid.";

    private final UserRepository users;
    private final OtpChallengeRepository otps;
    private final PasswordEncoder encoder;
    private final SessionService sessions;
    private final AuditService audit;
    private final Clock clock;
    private final boolean showDemoOtp;
    private final SecureRandom random = new SecureRandom();
    private final String dummyHash;

    public AuthService(UserRepository users, OtpChallengeRepository otps, PasswordEncoder encoder,
                       SessionService sessions, AuditService audit, Clock clock,
                       @Value("${crave.demo.show-otp:true}") boolean showDemoOtp) {
        this.users = users;
        this.otps = otps;
        this.encoder = encoder;
        this.sessions = sessions;
        this.audit = audit;
        this.clock = clock;
        this.showDemoOtp = showDemoOtp;
        this.dummyHash = encoder.encode("timing-equaliser");
    }

    @Transactional
    public User register(RegisterRequest req, HttpServletRequest request, HttpServletResponse response) {
        String email = req.email().trim().toLowerCase();
        String phone = PasswordRules.normalizePhone("phone", req.phone());
        PasswordRules.checkPassword("password", req.password());
        if (!req.password().equals(req.confirmPassword())) {
            throw ApiException.field("confirmPassword", "Passwords do not match.");
        }
        if (users.existsByEmailIgnoreCase(email)) {
            throw ApiException.field("email", "An account with this email address already exists.");
        }
        User user = new User();
        user.setFullName((req.firstName().trim() + " " + req.lastName().trim()).trim());
        user.setEmail(email);
        user.setPhone(phone);
        user.setPasswordHash(encoder.encode(req.password()));
        user.setRole(Role.CUSTOMER);
        user.setCreatedAt(clock.instant());
        users.save(user);
        sessions.signIn(user, request, response);
        return user;
    }

    /**
     * Step 1 of sign-in. Customers and staff get a session straight away;
     * managers must also pass a one-time code (Manager FR 1).
     */
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResponse login(String rawEmail, String password, HttpServletRequest request,
                               HttpServletResponse response) {
        Instant now = clock.instant();
        User user = users.findByEmailIgnoreCase(rawEmail.trim()).orElse(null);
        if (user == null) {
            encoder.matches(password, dummyHash); // keep response time similar for unknown emails
            throw new ApiException(HttpStatus.UNAUTHORIZED, INVALID);
        }
        if (user.getLockedUntil() != null && now.isBefore(user.getLockedUntil())) {
            long minutes = Math.max(1, Duration.between(now, user.getLockedUntil()).toMinutes() + 1);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed sign-in attempts. Try again in " + minutes + " minute(s).");
        }
        if (!encoder.matches(password, user.getPasswordHash())) {
            user.setFailedLogins(user.getFailedLogins() + 1);
            if (user.getFailedLogins() >= MAX_FAILED_LOGINS) {
                user.setLockedUntil(now.plus(LOCKOUT));
                user.setFailedLogins(0);
            }
            throw new ApiException(HttpStatus.UNAUTHORIZED, INVALID);
        }
        if (!user.isActive()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "This account is no longer active. Please contact a manager.");
        }
        user.setFailedLogins(0);
        user.setLockedUntil(null);

        if (user.getRole() == Role.MANAGER) {
            String code = String.format("%06d", random.nextInt(1_000_000));
            OtpChallenge challenge = new OtpChallenge();
            challenge.setId(UUID.randomUUID().toString());
            challenge.setUser(user);
            challenge.setCodeHash(encoder.encode(code));
            challenge.setExpiresAt(now.plusSeconds(OtpChallenge.VALID_SECONDS));
            otps.save(challenge);
            // Simulated delivery: in the prototype the code is shown on screen instead of emailed.
            return LoginResponse.otp(challenge.getId(), showDemoOtp ? code : null);
        }
        sessions.signIn(user, request, response);
        return LoginResponse.signedIn(user, null);
    }

    /** Step 2 for managers. Attempts are counted even though an exception is thrown. */
    @Transactional(noRollbackFor = ApiException.class)
    public User verifyOtp(String challengeId, String code, HttpServletRequest request, HttpServletResponse response) {
        Instant now = clock.instant();
        OtpChallenge challenge = otps.findById(challengeId).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "This verification code has expired. Please sign in again."));
        if (!challenge.isUsable(now)) {
            challenge.setUsed(true);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "This verification code has expired. Please sign in again.");
        }
        if (code == null || !code.matches("\\d{6}") || !encoder.matches(code, challenge.getCodeHash())) {
            challenge.setAttempts(challenge.getAttempts() + 1);
            int left = OtpChallenge.MAX_ATTEMPTS - challenge.getAttempts();
            if (left <= 0) {
                challenge.setUsed(true);
                throw new ApiException(HttpStatus.UNAUTHORIZED,
                        "Too many incorrect codes. This code has expired - please sign in again.");
            }
            throw new ApiException(HttpStatus.UNAUTHORIZED,
                    "Incorrect verification code. " + left + " attempt(s) remaining.");
        }
        challenge.setUsed(true);
        User user = challenge.getUser();
        if (!user.isActive()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "This account is no longer active.");
        }
        sessions.signIn(user, request, response);
        audit.record(user, "MANAGER_SIGN_IN", "Signed in with password and verification code");
        return user;
    }
}
