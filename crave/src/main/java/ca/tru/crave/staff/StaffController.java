package ca.tru.crave.staff;

import ca.tru.crave.staff.EmployeeService.EmployeeDto;
import ca.tru.crave.staff.EmployeeService.EmployeeRequest;
import ca.tru.crave.staff.StaffService.Attendance;
import ca.tru.crave.staff.StaffService.ShiftDto;
import ca.tru.crave.staff.StaffService.ShiftRequest;
import ca.tru.crave.staff.StaffService.TimesheetRow;
import ca.tru.crave.user.CurrentUser;
import ca.tru.crave.user.User;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StaffController {

    private final StaffService staff;
    private final EmployeeService employees;
    private final CurrentUser currentUser;
    private final Clock clock;

    public StaffController(StaffService staff, EmployeeService employees, CurrentUser currentUser, Clock clock) {
        this.staff = staff;
        this.employees = employees;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    // ------------------------------------------------------------ any staff member

    @GetMapping("/api/staff/me")
    public Map<String, Object> me() {
        User me = currentUser.get();
        return Map.of("attendance", staff.attendance(me), "shifts", staff.myShifts(me), "role", me.getRole());
    }

    @PostMapping("/api/staff/clock-in")
    public Attendance clockIn(@RequestBody Map<String, String> body) {
        return staff.clockIn(currentUser.get(), body.get("pin"));
    }

    @PostMapping("/api/staff/clock-out")
    public Attendance clockOut(@RequestBody Map<String, String> body) {
        return staff.clockOut(currentUser.get(), body.get("pin"));
    }

    // ------------------------------------------------------------ manager

    @GetMapping("/api/manager/employees")
    public List<EmployeeDto> employees() {
        return employees.list();
    }

    @PostMapping("/api/manager/employees")
    public EmployeeDto createEmployee(@RequestBody EmployeeRequest req) {
        return employees.create(currentUser.get(), req);
    }

    @PutMapping("/api/manager/employees/{id}")
    public EmployeeDto updateEmployee(@PathVariable Long id, @RequestBody EmployeeRequest req) {
        return employees.update(currentUser.get(), id, req);
    }

    @PostMapping("/api/manager/employees/{id}/active")
    public EmployeeDto setActive(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        return employees.setActive(currentUser.get(), id, Boolean.TRUE.equals(body.get("active")));
    }

    @GetMapping("/api/manager/shifts")
    public List<ShiftDto> shifts(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate start = from == null ? LocalDate.now(clock) : from;
        return staff.shifts(start, to == null ? start.plusDays(13) : to);
    }

    @PostMapping("/api/manager/shifts")
    public ShiftDto createShift(@RequestBody ShiftRequest req) {
        return staff.createShift(currentUser.get(), req);
    }

    @DeleteMapping("/api/manager/shifts/{id}")
    public Map<String, Object> deleteShift(@PathVariable Long id) {
        staff.deleteShift(currentUser.get(), id);
        return Map.of("ok", true);
    }

    @GetMapping("/api/manager/timesheet")
    public List<TimesheetRow> timesheet(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate end = to == null ? LocalDate.now(clock) : to;
        return staff.timesheet(from == null ? end.minusDays(6) : from, end);
    }
}
