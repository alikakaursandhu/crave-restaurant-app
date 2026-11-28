package ca.tru.crave.user;

import ca.tru.crave.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Resolves the signed-in user from the security context and re-checks that the account is still active. */
@Component
public class CurrentUser {

    private final UserRepository users;

    public CurrentUser(UserRepository users) {
        this.users = users;
    }

    public CraveUserDetails principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof CraveUserDetails details)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Your session has expired. Please sign in again.");
        }
        return details;
    }

    /** Not read-only on purpose: callers may modify the returned (managed) user. */
    @Transactional
    public User get() {
        User user = users.findById(principal().getId())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Your session has expired. Please sign in again."));
        if (!user.isActive()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "This account is no longer active.");
        }
        return user;
    }
}
