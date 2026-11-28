package ca.tru.crave.user;

import ca.tru.crave.user.AuthDtos.LoginRequest;
import ca.tru.crave.user.AuthDtos.LoginResponse;
import ca.tru.crave.user.AuthDtos.Me;
import ca.tru.crave.user.AuthDtos.OtpRequest;
import ca.tru.crave.user.AuthDtos.RegisterRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final UserRepository users;

    public AuthController(AuthService authService, UserRepository users) {
        this.authService = authService;
        this.users = users;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse register(@Valid @RequestBody RegisterRequest req, HttpServletRequest request,
                                  HttpServletResponse response) {
        User user = authService.register(req, request, response);
        return LoginResponse.signedIn(user, "Account created successfully.");
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest request,
                               HttpServletResponse response) {
        return authService.login(req.email(), req.password(), request, response);
    }

    @PostMapping("/verify-otp")
    public LoginResponse verifyOtp(@Valid @RequestBody OtpRequest req, HttpServletRequest request,
                                   HttpServletResponse response) {
        return LoginResponse.signedIn(authService.verifyOtp(req.challengeId(), req.code(), request, response), null);
    }

    /** Returns the current user, or authenticated=false for guests. Also primes the CSRF cookie. */
    @GetMapping("/me")
    public Map<String, Object> me() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        Map<String, Object> body = new HashMap<>();
        if (auth != null && auth.getPrincipal() instanceof CraveUserDetails details) {
            users.findById(details.getId()).filter(User::isActive).ifPresent(u -> body.put("user", Me.from(u)));
        }
        body.put("authenticated", body.containsKey("user"));
        return body;
    }
}
