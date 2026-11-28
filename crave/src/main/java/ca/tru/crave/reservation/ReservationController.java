package ca.tru.crave.reservation;

import ca.tru.crave.reservation.ReservationDtos.Availability;
import ca.tru.crave.reservation.ReservationDtos.ReservationDto;
import ca.tru.crave.reservation.ReservationDtos.ReservationRequest;
import ca.tru.crave.reservation.ReservationDtos.SeatRequest;
import ca.tru.crave.reservation.ReservationDtos.TableView;
import ca.tru.crave.user.CurrentUser;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReservationController {

    private final ReservationService reservations;
    private final TableService tableService;
    private final CurrentUser currentUser;
    private final Clock clock;

    public ReservationController(ReservationService reservations, TableService tableService, CurrentUser currentUser,
                                 Clock clock) {
        this.reservations = reservations;
        this.tableService = tableService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- public / customer

    @GetMapping("/api/public/availability")
    public Availability availability(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                     @RequestParam int partySize) {
        return reservations.availability(date, partySize);
    }

    @PostMapping("/api/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationDto book(@RequestBody ReservationRequest req) {
        return reservations.book(currentUser.get(), req);
    }

    @GetMapping("/api/reservations")
    public List<ReservationDto> mine() {
        return reservations.mine(currentUser.get());
    }

    @PostMapping("/api/reservations/{id}/cancel")
    public ReservationDto cancel(@PathVariable Long id) {
        return reservations.cancelMine(currentUser.get(), id);
    }

    // ---------------------------------------------------------------- staff

    @GetMapping("/api/staff/reservations")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    public List<ReservationDto> forDate(@RequestParam(required = false)
                                        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return reservations.forDate(date == null ? LocalDate.now(clock) : date);
    }

    @PostMapping("/api/staff/reservations")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationDto staffBook(@RequestBody ReservationRequest req) {
        return reservations.book(currentUser.get(), req);
    }

    @PostMapping("/api/staff/reservations/{id}/seat")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    public ReservationDto seat(@PathVariable Long id) {
        return tableService.seatReservation(currentUser.get(), id);
    }

    @PostMapping("/api/staff/reservations/{id}/status")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    public ReservationDto setStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return reservations.staffSetStatus(currentUser.get(), id, ReservationStatus.valueOf(body.get("status")));
    }

    @GetMapping("/api/staff/tables")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    public List<TableView> floor() {
        return tableService.floor();
    }

    @PostMapping("/api/staff/tables/{id}/seat")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    public TableView seatWalkIn(@PathVariable Long id, @RequestBody SeatRequest req) {
        return tableService.seatWalkIn(currentUser.get(), id, req.partySize() == null ? 0 : req.partySize(),
                req.guestName(), req.expectedVersion());
    }

    @PostMapping("/api/staff/tables/{id}/clear")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    public TableView clear(@PathVariable Long id, @RequestBody(required = false) SeatRequest req) {
        return tableService.clear(currentUser.get(), id, req == null ? null : req.expectedVersion());
    }
}
