package ca.tru.crave.staff;

import ca.tru.crave.audit.AuditService;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.notification.NotificationService;
import ca.tru.crave.user.User;
import ca.tru.crave.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Attendance (clock in/out with staff PIN) and shift scheduling. */
@Service
public class StaffService {

    private final TimeEntryRepository entries;
    private final ShiftRepository shifts;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final NotificationService notifications;
    private final AuditService audit;
    private final Clock clock;
    private final ZoneId zone;

    public StaffService(TimeEntryRepository entries, ShiftRepository shifts, UserRepository users,
                        PasswordEncoder encoder, NotificationService notifications, AuditService audit, Clock clock,
                        ZoneId zone) {
        this.entries = entries;
        this.shifts = shifts;
        this.users = users;
        this.encoder = encoder;
        this.notifications = notifications;
        this.audit = audit;
        this.clock = clock;
        this.zone = zone;
    }

    public record Attendance(boolean clockedIn, Instant clockInAt, List<Instant[]> recent) {
    }

    public record ShiftDto(Long id, Long employeeId, String employeeName, String role, LocalDate date,
                           LocalTime startTime, LocalTime endTime, String note) {
        static ShiftDto from(Shift s) {
            return new ShiftDto(s.getId(), s.getEmployee().getId(), s.getEmployee().getFullName(),
                    s.getEmployee().getRole().name(), s.getShiftDate(), s.getStartTime(), s.getEndTime(), s.getNote());
        }
    }

    public record ShiftRequest(Long employeeId, LocalDate date, LocalTime startTime, LocalTime endTime, String note) {
    }

    public record TimesheetRow(Long id, String employeeName, String role, Instant clockIn, Instant clockOut,
                               Double hours) {
    }

    @Transactional(readOnly = true)
    public Attendance attendance(User staff) {
        var open = entries.findFirstByEmployeeIdAndClockOutIsNullOrderByClockInDesc(staff.getId());
        List<Instant[]> recent = entries.findTop10ByEmployeeIdOrderByClockInDesc(staff.getId()).stream()
                .map(e -> new Instant[]{e.getClockIn(), e.getClockOut()}).toList();
        return new Attendance(open.isPresent(), open.map(TimeEntry::getClockIn).orElse(null), recent);
    }

    public boolean isClockedIn(Long userId) {
        return entries.existsByEmployeeIdAndClockOutIsNull(userId);
    }

    @Transactional
    public Attendance clockIn(User staff, String pin) {
        verifyPin(staff, pin);
        if (entries.existsByEmployeeIdAndClockOutIsNull(staff.getId())) {
            throw ApiException.conflict("You are already clocked in.");
        }
        TimeEntry e = new TimeEntry();
        e.setEmployee(staff);
        e.setClockIn(clock.instant());
        entries.save(e);
        return attendance(staff);
    }

    @Transactional
    public Attendance clockOut(User staff, String pin) {
        verifyPin(staff, pin);
        TimeEntry open = entries.findFirstByEmployeeIdAndClockOutIsNullOrderByClockInDesc(staff.getId())
                .orElseThrow(() -> ApiException.conflict("Clock-out rejected: no clock-in record was found for you."));
        open.setClockOut(clock.instant());
        return attendance(staff);
    }

    private void verifyPin(User staff, String pin) {
        if (staff.getPinHash() == null) {
            throw ApiException.badRequest("No staff PIN is set for your account. Ask a manager to set one.");
        }
        if (pin == null || !encoder.matches(pin, staff.getPinHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Incorrect staff PIN.");
        }
    }

    // ------------------------------------------------------------ shifts

    @Transactional(readOnly = true)
    public List<ShiftDto> myShifts(User staff) {
        return shifts.findByEmployeeIdAndShiftDateGreaterThanEqualOrderByShiftDateAscStartTimeAsc(staff.getId(),
                LocalDate.now(clock)).stream().limit(14).map(ShiftDto::from).toList();
    }

    @Transactional(readOnly = true)
    public List<ShiftDto> shifts(LocalDate from, LocalDate to) {
        if (to.isBefore(from) || Duration.between(from.atStartOfDay(), to.atStartOfDay()).toDays() > 62) {
            throw ApiException.badRequest("Choose a date range of up to 62 days.");
        }
        return shifts.findByShiftDateBetweenOrderByShiftDateAscStartTimeAsc(from, to).stream().map(ShiftDto::from).toList();
    }

    @Transactional
    public ShiftDto createShift(User manager, ShiftRequest req) {
        if (req.employeeId() == null || req.date() == null || req.startTime() == null || req.endTime() == null) {
            throw ApiException.badRequest("Employee, date, start and end time are required.");
        }
        User employee = users.findById(req.employeeId())
                .filter(u -> u.getRole().isStaff() && u.isActive())
                .orElseThrow(() -> ApiException.field("employeeId", "Choose an active staff member."));
        if (!req.endTime().isAfter(req.startTime())) {
            throw ApiException.field("endTime", "Shift end must be after the start time.");
        }
        if (Duration.between(req.startTime(), req.endTime()).toHours() > 12) {
            throw ApiException.field("endTime", "Shifts cannot be longer than 12 hours.");
        }
        if (req.date().isBefore(LocalDate.now(clock))) {
            throw ApiException.field("date", "Shifts cannot be scheduled in the past.");
        }
        for (Shift other : shifts.findByEmployeeIdAndShiftDate(employee.getId(), req.date())) {
            if (other.getStartTime().isBefore(req.endTime()) && other.getEndTime().isAfter(req.startTime())) {
                throw ApiException.conflict("Shift conflict: " + employee.getFullName() + " already works "
                        + other.getStartTime() + "-" + other.getEndTime() + " that day.");
            }
        }
        Shift s = new Shift();
        s.setEmployee(employee);
        s.setShiftDate(req.date());
        s.setStartTime(req.startTime());
        s.setEndTime(req.endTime());
        s.setNote(req.note() == null || req.note().isBlank() ? null : req.note().trim());
        s.setCreatedBy(manager.getFullName());
        s.setCreatedAt(clock.instant());
        shifts.save(s);
        notifications.notifyUser(employee, "shift:" + s.getId(), "New shift scheduled",
                "You're scheduled on " + req.date() + " from " + req.startTime() + " to " + req.endTime() + ".",
                "#/staff");
        audit.record(manager, "SHIFT_CREATED", employee.getFullName() + " " + req.date() + " " + req.startTime() + "-" + req.endTime());
        return ShiftDto.from(s);
    }

    @Transactional
    public void deleteShift(User manager, Long id) {
        Shift s = shifts.findById(id).orElseThrow(() -> ApiException.notFound("Shift not found."));
        shifts.delete(s);
        notifications.notifyUser(s.getEmployee(), "shift:" + id + ":removed", "Shift removed",
                "Your shift on " + s.getShiftDate() + " (" + s.getStartTime() + "-" + s.getEndTime() + ") was removed.",
                "#/staff");
        audit.record(manager, "SHIFT_DELETED", s.getEmployee().getFullName() + " " + s.getShiftDate());
    }

    @Transactional(readOnly = true)
    public List<TimesheetRow> timesheet(LocalDate from, LocalDate to) {
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
        return entries.findByClockInBetweenOrderByClockInDesc(start, end).stream()
                .map(e -> new TimesheetRow(e.getId(), e.getEmployee().getFullName(), e.getEmployee().getRole().name(),
                        e.getClockIn(), e.getClockOut(), e.getClockOut() == null ? null
                        : Math.round(Duration.between(e.getClockIn(), e.getClockOut()).toMinutes() / 6.0) / 10.0))
                .toList();
    }
}
