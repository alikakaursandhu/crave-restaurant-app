package ca.tru.crave.user;

import ca.tru.crave.common.ApiException;
import ca.tru.crave.notification.NotificationService;
import ca.tru.crave.user.AuthDtos.Me;
import ca.tru.crave.user.AuthDtos.PasswordChange;
import ca.tru.crave.user.AuthDtos.ProfileUpdate;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Customer FR 10 - Profile management (also used by staff for their own details). */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final CurrentUser currentUser;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final SessionService sessions;
    private final NotificationService notifications;
    private final Clock clock;

    public ProfileController(CurrentUser currentUser, UserRepository users, PasswordEncoder encoder,
                             SessionService sessions, NotificationService notifications, Clock clock) {
        this.currentUser = currentUser;
        this.users = users;
        this.encoder = encoder;
        this.sessions = sessions;
        this.notifications = notifications;
        this.clock = clock;
    }

    @GetMapping
    public Me get() {
        return Me.from(currentUser.get());
    }

    @PutMapping
    @Transactional
    public Me update(@Valid @RequestBody ProfileUpdate req) {
        User user = currentUser.get();
        user.setFullName(req.fullName().trim());
        if (req.phone() != null && !req.phone().isBlank()) {
            user.setPhone(PasswordRules.normalizePhone("phone", req.phone()));
        }
        user.setDefaultAddress(req.defaultAddress() == null || req.defaultAddress().isBlank()
                ? null : req.defaultAddress().trim());
        return Me.from(users.save(user));
    }

    /**
     * Verifies the current password, stores the new salted hash and invalidates every
     * other active session for this account.
     */
    @PostMapping("/password")
    @Transactional
    public Map<String, Object> changePassword(@Valid @RequestBody PasswordChange req, HttpServletRequest request) {
        User user = currentUser.get();
        if (!encoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw ApiException.field("currentPassword", "The current password entered is incorrect.");
        }
        PasswordRules.checkPassword("newPassword", req.newPassword());
        if (!req.newPassword().equals(req.confirmPassword())) {
            throw ApiException.field("confirmPassword", "Passwords do not match.");
        }
        if (encoder.matches(req.newPassword(), user.getPasswordHash())) {
            throw ApiException.field("newPassword", "Choose a password you have not just used.");
        }
        user.setPasswordHash(encoder.encode(req.newPassword()));
        users.save(user);
        int signedOut = sessions.expireOtherSessions(user.getId(), request.getSession().getId());
        notifications.notifyUser(user, "password:" + clock.millis(), "Password changed",
                "Your password was changed. Other devices have been signed out.", "#/profile");
        return Map.of("message", "Password updated. " + signedOut + " other session(s) were signed out.",
                "otherSessionsSignedOut", signedOut);
    }
}
