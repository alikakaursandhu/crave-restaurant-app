package ca.tru.crave.user;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;

/**
 * Creates authenticated server-side sessions and can invalidate a user's other sessions
 * (Customer FR 10: after a password change, other active sessions are invalidated).
 */
@Service
public class SessionService {

    private final SessionRegistry sessionRegistry;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    public SessionService(SessionRegistry sessionRegistry) {
        this.sessionRegistry = sessionRegistry;
    }

    public void signIn(User user, HttpServletRequest request, HttpServletResponse response) {
        CraveUserDetails principal = new CraveUserDetails(user);
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities());

        HttpSession existing = request.getSession(false);
        if (existing != null) {
            request.changeSessionId(); // protects against session fixation
        } else {
            request.getSession(true);
        }

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        sessionRegistry.registerNewSession(request.getSession().getId(), principal);
    }

    public int expireOtherSessions(Long userId, String keepSessionId) {
        int count = 0;
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            if (principal instanceof CraveUserDetails details && details.getId().equals(userId)) {
                for (SessionInformation info : sessionRegistry.getAllSessions(principal, false)) {
                    if (!info.getSessionId().equals(keepSessionId)) {
                        info.expireNow();
                        count++;
                    }
                }
            }
        }
        return count;
    }

    public int expireAllSessions(Long userId) {
        return expireOtherSessions(userId, "");
    }
}
