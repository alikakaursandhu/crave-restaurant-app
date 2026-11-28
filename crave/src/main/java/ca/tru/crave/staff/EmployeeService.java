package ca.tru.crave.staff;

import ca.tru.crave.audit.AuditService;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.user.PasswordRules;
import ca.tru.crave.user.Role;
import ca.tru.crave.user.SessionService;
import ca.tru.crave.user.User;
import ca.tru.crave.user.UserRepository;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manager administration of staff accounts. The final active manager can never be deactivated. */
@Service
public class EmployeeService {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final SessionService sessions;
    private final StaffService staffService;
    private final AuditService audit;
    private final Clock clock;

    public EmployeeService(UserRepository users, PasswordEncoder encoder, SessionService sessions,
                           StaffService staffService, AuditService audit, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.sessions = sessions;
        this.staffService = staffService;
        this.audit = audit;
        this.clock = clock;
    }

    public record EmployeeDto(Long id, String fullName, String email, String phone, Role role, boolean active,
                              boolean hasPin, boolean clockedIn) {
    }

    public record EmployeeRequest(String fullName, String email, String phone, Role role, String password, String pin) {
    }

    @Transactional(readOnly = true)
    public List<EmployeeDto> list() {
        return users.findByRoleInOrderByFullNameAsc(EnumSet.of(Role.SERVICE, Role.KITCHEN, Role.RIDER, Role.MANAGER))
                .stream().map(this::toDto).toList();
    }

    private EmployeeDto toDto(User u) {
        return new EmployeeDto(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(), u.getRole(), u.isActive(),
                u.getPinHash() != null, staffService.isClockedIn(u.getId()));
    }

    @Transactional
    public EmployeeDto create(User manager, EmployeeRequest req) {
        if (req.fullName() == null || req.fullName().isBlank()) {
            throw ApiException.field("fullName", "Full name is required.");
        }
        if (req.email() == null || !req.email().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw ApiException.field("email", "Please enter a valid email address.");
        }
        if (users.existsByEmailIgnoreCase(req.email().trim())) {
            throw ApiException.field("email", "An account with this email address already exists.");
        }
        if (req.role() == null || req.role() == Role.CUSTOMER) {
            throw ApiException.field("role", "Choose a staff role.");
        }
        PasswordRules.checkPassword("password", req.password());
        PasswordRules.checkPin("pin", req.pin());
        User u = new User();
        u.setFullName(req.fullName().trim());
        u.setEmail(req.email().trim().toLowerCase());
        u.setPhone(req.phone() == null || req.phone().isBlank() ? null : PasswordRules.normalizePhone("phone", req.phone()));
        u.setRole(req.role());
        u.setPasswordHash(encoder.encode(req.password()));
        u.setPinHash(encoder.encode(req.pin()));
        u.setCreatedAt(clock.instant());
        users.save(u);
        audit.record(manager, "EMPLOYEE_CREATED", u.getFullName() + " (" + u.getRole() + ")");
        return toDto(u);
    }

    @Transactional
    public EmployeeDto update(User manager, Long id, EmployeeRequest req) {
        User u = staffMember(id);
        if (req.fullName() != null && !req.fullName().isBlank()) {
            u.setFullName(req.fullName().trim());
        }
        if (req.phone() != null) {
            u.setPhone(req.phone().isBlank() ? null : PasswordRules.normalizePhone("phone", req.phone()));
        }
        if (req.role() != null && req.role() != u.getRole()) {
            if (req.role() == Role.CUSTOMER) {
                throw ApiException.field("role", "Choose a staff role.");
            }
            if (u.getRole() == Role.MANAGER && u.isActive() && users.countByRoleAndActiveTrue(Role.MANAGER) <= 1) {
                throw ApiException.conflict("You cannot change the role of the final active manager.");
            }
            audit.record(manager, "EMPLOYEE_ROLE_CHANGED", u.getFullName() + " " + u.getRole() + " -> " + req.role());
            u.setRole(req.role());
            sessions.expireAllSessions(u.getId()); // new permissions take effect at next sign-in
        }
        if (req.pin() != null && !req.pin().isBlank()) {
            PasswordRules.checkPin("pin", req.pin());
            u.setPinHash(encoder.encode(req.pin()));
            audit.record(manager, "EMPLOYEE_PIN_RESET", u.getFullName());
        }
        if (req.password() != null && !req.password().isBlank()) {
            PasswordRules.checkPassword("password", req.password());
            u.setPasswordHash(encoder.encode(req.password()));
            sessions.expireAllSessions(u.getId());
            audit.record(manager, "EMPLOYEE_PASSWORD_RESET", u.getFullName());
        }
        return toDto(u);
    }

    @Transactional
    public EmployeeDto setActive(User manager, Long id, boolean active) {
        User u = staffMember(id);
        if (!active && u.getRole() == Role.MANAGER && u.isActive() && users.countByRoleAndActiveTrue(Role.MANAGER) <= 1) {
            throw ApiException.conflict("You cannot deactivate the final active manager account.");
        }
        u.setActive(active);
        if (!active) {
            sessions.expireAllSessions(u.getId());
        }
        audit.record(manager, active ? "EMPLOYEE_ACTIVATED" : "EMPLOYEE_DEACTIVATED", u.getFullName());
        return toDto(u);
    }

    private User staffMember(Long id) {
        return users.findById(id).filter(u -> u.getRole().isStaff())
                .orElseThrow(() -> ApiException.notFound("Employee not found."));
    }
}
