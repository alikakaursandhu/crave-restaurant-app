package ca.tru.crave.reservation;

import ca.tru.crave.common.ApiException;
import ca.tru.crave.notification.NotificationService;
import ca.tru.crave.reservation.ReservationDtos.Availability;
import ca.tru.crave.reservation.ReservationDtos.ReservationDto;
import ca.tru.crave.reservation.ReservationDtos.ReservationRequest;
import ca.tru.crave.reservation.ReservationDtos.Slot;
import ca.tru.crave.settings.RestaurantSettings;
import ca.tru.crave.settings.SettingsService;
import ca.tru.crave.user.PasswordRules;
import ca.tru.crave.user.Role;
import ca.tru.crave.user.User;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Table reservations (Customer FR 8): 1-12 guests, within the next 30 days, half-hour slots,
 * 90-minute windows, and never two overlapping bookings on the same table.
 */
@Service
public class ReservationService {

    public static final int MIN_PARTY = 1;
    public static final int MAX_PARTY = 12;
    public static final int DAYS_AHEAD = 30;
    private static final DateTimeFormatter NICE = DateTimeFormatter.ofPattern("EEE MMM d 'at' HH:mm");
    private static final String REF_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final ReservationRepository reservations;
    private final RestaurantTableRepository tables;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public ReservationService(ReservationRepository reservations, RestaurantTableRepository tables,
                              SettingsService settings, NotificationService notifications, Clock clock) {
        this.reservations = reservations;
        this.tables = tables;
        this.settings = settings;
        this.notifications = notifications;
        this.clock = clock;
    }

    // ------------------------------------------------------------ availability

    @Transactional(readOnly = true)
    public Availability availability(LocalDate date, int partySize) {
        checkParty(partySize);
        checkDate(date);
        RestaurantSettings s = settings.get();
        List<RestaurantTable> candidates = tables.findByActiveTrueOrderByIdAsc().stream()
                .filter(t -> t.getCapacity() >= partySize).toList();
        List<Reservation> dayBookings = reservations.findOverlapping(ReservationStatus.BLOCKING,
                date.atStartOfDay(), date.plusDays(1).atStartOfDay());
        List<Slot> slots = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now(clock);
        for (LocalTime t : slotTimes(s)) {
            LocalDateTime start = date.atTime(t);
            boolean available = start.isAfter(now) && freeTable(candidates, dayBookings, start, null).isPresent();
            slots.add(new Slot(t, available));
        }
        LocalDate today = LocalDate.now(clock);
        return new Availability(date, partySize, slots, today, today.plusDays(DAYS_AHEAD));
    }

    static List<LocalTime> slotTimes(RestaurantSettings s) {
        List<LocalTime> times = new ArrayList<>();
        LocalTime t = roundUpToHalfHour(s.getOpenTime());
        LocalTime last = s.getCloseTime().minusMinutes(Reservation.DURATION_MINUTES);
        while (!t.isAfter(last)) {
            times.add(t);
            LocalTime next = t.plusMinutes(30);
            if (next.isBefore(t)) {
                break; // wrapped past midnight
            }
            t = next;
        }
        return times;
    }

    private static LocalTime roundUpToHalfHour(LocalTime t) {
        int mins = t.getMinute();
        if (mins == 0 || mins == 30) {
            return t.withSecond(0).withNano(0);
        }
        return mins < 30 ? t.withMinute(30).withSecond(0).withNano(0) : t.plusHours(1).withMinute(0).withSecond(0).withNano(0);
    }

    private static Optional<RestaurantTable> freeTable(List<RestaurantTable> candidates, List<Reservation> bookings,
                                                      LocalDateTime start, RestaurantTable.Zone preference) {
        LocalDateTime end = start.plusMinutes(Reservation.DURATION_MINUTES);
        List<RestaurantTable> free = candidates.stream()
                .filter(t -> bookings.stream().noneMatch(r -> r.getDiningTable().getId().equals(t.getId())
                        && r.getStartAt().isBefore(end) && r.getEndAt().isAfter(start)))
                .sorted(Comparator.comparingInt(RestaurantTable::getCapacity).thenComparing(RestaurantTable::getId))
                .toList();
        if (preference != null) {
            Optional<RestaurantTable> preferred = free.stream().filter(t -> t.getZone() == preference).findFirst();
            if (preferred.isPresent()) {
                return preferred;
            }
        }
        return free.stream().findFirst();
    }

    // ------------------------------------------------------------ booking

    @Transactional
    public ReservationDto book(User actor, ReservationRequest req) {
        if (req.idempotencyKey() != null && !req.idempotencyKey().isBlank()) {
            Optional<Reservation> existing = reservations.findByIdempotencyKey(req.idempotencyKey());
            if (existing.isPresent()) {
                return ReservationDto.from(existing.get(), true); // repeated click -> same booking
            }
        }
        int party = req.partySize() == null ? 0 : req.partySize();
        checkParty(party);
        if (req.date() == null || req.time() == null) {
            throw ApiException.badRequest("Choose a date and time.");
        }
        checkDate(req.date());
        RestaurantSettings s = settings.get();
        LocalTime time = req.time().withSecond(0).withNano(0);
        if (!slotTimes(s).contains(time)) {
            throw ApiException.field("time", "Choose a half-hour time between " + s.getOpenTime() + " and "
                    + s.getCloseTime().minusMinutes(Reservation.DURATION_MINUTES) + ".");
        }
        LocalDateTime start = req.date().atTime(time);
        if (!start.isAfter(LocalDateTime.now(clock))) {
            throw ApiException.field("time", "That time has already passed. Please choose a future time.");
        }
        String notes = req.notes() == null || req.notes().isBlank() ? null : req.notes().trim();
        if (notes != null && notes.length() > 200) {
            throw ApiException.field("notes", "Notes must be 200 characters or fewer.");
        }

        boolean staffBooking = actor.getRole().isStaff();
        String guestName = staffBooking ? req.guestName() : actor.getFullName();
        String phone = staffBooking ? req.phone() : actor.getPhone();
        if (guestName == null || guestName.isBlank()) {
            throw ApiException.field("guestName", "Enter the guest's name.");
        }
        if (staffBooking && phone != null && !phone.isBlank()) {
            phone = PasswordRules.normalizePhone("phone", phone);
        }

        LocalDateTime end = start.plusMinutes(Reservation.DURATION_MINUTES);
        // Lock candidate tables, then check for overlaps inside the same transaction.
        List<RestaurantTable> candidates = tables.lockCandidates(party);
        List<Reservation> overlapping = reservations.findOverlapping(ReservationStatus.BLOCKING, start, end);
        Optional<RestaurantTable> table = freeTable(candidates, overlapping, start, req.seatingPreference());
        if (table.isEmpty()) {
            List<String> alternatives = alternatives(req.date(), party, time);
            throw new ApiException(HttpStatus.CONFLICT,
                    "No table is available at " + time + " for " + party + " guest(s)."
                            + (alternatives.isEmpty() ? " Please try another day." : " Try one of the suggested times."),
                    Map.of("alternatives", alternatives));
        }

        Reservation r = new Reservation();
        r.setReference(newReference());
        r.setIdempotencyKey(req.idempotencyKey() == null || req.idempotencyKey().isBlank() ? null : req.idempotencyKey());
        r.setCustomer(staffBooking ? null : actor);
        r.setGuestName(guestName.trim());
        r.setPhone(phone);
        r.setPartySize(party);
        r.setStartAt(start);
        r.setEndAt(end);
        r.setDiningTable(table.get());
        r.setSeatingPreference(req.seatingPreference());
        r.setNotes(notes);
        r.setStatus(ReservationStatus.CONFIRMED);
        r.setCreatedBy(actor.getFullName());
        r.setCreatedAt(clock.instant());
        reservations.save(r);

        String when = start.format(NICE);
        if (!staffBooking) {
            notifications.notifyUser(actor, "reservation:" + r.getId() + ":CONFIRMED", "Table booked",
                    "Booking " + r.getReference() + " confirmed for " + party + " on " + when + ".", "#/reservations");
        }
        notifications.notifyRole(Role.SERVICE, "reservation:" + r.getId() + ":NEW", "New reservation",
                r.getGuestName() + ", party of " + party + ", " + when + " (" + r.getDiningTable().getLabel() + ").",
                "#/staff/reservations");
        return ReservationDto.from(r, true);
    }

    private List<String> alternatives(LocalDate date, int party, LocalTime wanted) {
        Availability a = availability(date, party);
        return a.slots().stream().filter(Slot::available)
                .sorted(Comparator.comparingLong(sl -> Math.abs(java.time.Duration.between(wanted, sl.time()).toMinutes())))
                .limit(4).map(sl -> sl.time().toString()).sorted().toList();
    }

    private String newReference() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder("RSV-");
            for (int i = 0; i < 6; i++) {
                sb.append(REF_CHARS.charAt(random.nextInt(REF_CHARS.length())));
            }
            String ref = sb.toString();
            if (!reservations.existsByReference(ref)) {
                return ref;
            }
        }
        throw new IllegalStateException("Could not generate a unique reservation reference");
    }

    // ------------------------------------------------------------ customer views

    @Transactional(readOnly = true)
    public List<ReservationDto> mine(User customer) {
        LocalDateTime now = LocalDateTime.now(clock);
        return reservations.findByCustomerIdOrderByStartAtDesc(customer.getId()).stream()
                .map(r -> ReservationDto.from(r, r.getStatus() == ReservationStatus.CONFIRMED && r.getStartAt().isAfter(now)))
                .toList();
    }

    @Transactional
    public ReservationDto cancelMine(User customer, Long id) {
        Reservation r = reservations.findById(id)
                .filter(x -> x.getCustomer() != null && x.getCustomer().getId().equals(customer.getId()))
                .orElseThrow(() -> ApiException.notFound("Reservation not found."));
        if (r.getStatus() != ReservationStatus.CONFIRMED || !r.getStartAt().isAfter(LocalDateTime.now(clock))) {
            throw ApiException.conflict("This reservation can no longer be cancelled online. Please call the restaurant.");
        }
        r.setStatus(ReservationStatus.CANCELLED);
        r.setUpdatedAt(clock.instant());
        notifications.notifyRole(Role.SERVICE, "reservation:" + r.getId() + ":CANCELLED", "Reservation cancelled",
                r.getGuestName() + " cancelled " + r.getReference() + " (" + r.getStartAt().format(NICE) + ").",
                "#/staff/reservations");
        return ReservationDto.from(r, false);
    }

    // ------------------------------------------------------------ staff views

    @Transactional(readOnly = true)
    public List<ReservationDto> forDate(LocalDate date) {
        return reservations.findByStartAtBetweenOrderByStartAtAsc(date.atStartOfDay(), date.plusDays(1).atStartOfDay())
                .stream().map(r -> ReservationDto.from(r, r.getStatus() == ReservationStatus.CONFIRMED)).toList();
    }

    @Transactional
    public ReservationDto staffSetStatus(User staff, Long id, ReservationStatus target) {
        Reservation r = reservations.findById(id).orElseThrow(() -> ApiException.notFound("Reservation not found."));
        if (r.getStatus() != ReservationStatus.CONFIRMED) {
            throw ApiException.conflict("Only confirmed reservations can be changed (current: " + r.getStatus() + ").");
        }
        if (target != ReservationStatus.CANCELLED && target != ReservationStatus.NO_SHOW) {
            throw ApiException.badRequest("Use Seat to check in a reservation.");
        }
        r.setStatus(target);
        r.setUpdatedAt(clock.instant());
        if (r.getCustomer() != null) {
            notifications.notifyUser(r.getCustomer(), "reservation:" + r.getId() + ":" + target,
                    target == ReservationStatus.CANCELLED ? "Reservation cancelled" : "Reservation marked as no-show",
                    "Booking " + r.getReference() + " for " + r.getStartAt().format(NICE) + " was "
                            + (target == ReservationStatus.CANCELLED ? "cancelled by the restaurant." : "marked as a no-show."),
                    "#/reservations");
        }
        return ReservationDto.from(r, false);
    }

    private static void checkParty(int party) {
        if (party < MIN_PARTY || party > MAX_PARTY) {
            throw ApiException.field("partySize", "Party size must be between 1 and 12 guests.");
        }
    }

    private void checkDate(LocalDate date) {
        LocalDate today = LocalDate.now(clock);
        if (date == null || date.isBefore(today)) {
            throw ApiException.field("date", "Dates in the past cannot be selected.");
        }
        if (date.isAfter(today.plusDays(DAYS_AHEAD))) {
            throw ApiException.field("date", "Choose a date within the next 30 days.");
        }
    }
}
