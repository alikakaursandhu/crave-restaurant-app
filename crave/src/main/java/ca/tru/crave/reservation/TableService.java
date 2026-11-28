package ca.tru.crave.reservation;

import ca.tru.crave.audit.AuditService;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.notification.NotificationService;
import ca.tru.crave.reservation.ReservationDtos.ReservationDto;
import ca.tru.crave.reservation.ReservationDtos.TableView;
import ca.tru.crave.user.User;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Floor management for service staff: seat walk-ins, check in reservations, clear tables. */
@Service
public class TableService {

    private final RestaurantTableRepository tables;
    private final ReservationRepository reservations;
    private final TableSessionRepository sessions;
    private final NotificationService notifications;
    private final AuditService audit;
    private final Clock clock;

    public TableService(RestaurantTableRepository tables, ReservationRepository reservations,
                        TableSessionRepository sessions, NotificationService notifications, AuditService audit,
                        Clock clock) {
        this.tables = tables;
        this.reservations = reservations;
        this.sessions = sessions;
        this.notifications = notifications;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TableView> floor() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Reservation> upcoming = reservations.findOverlapping(List.of(ReservationStatus.CONFIRMED),
                now.minusMinutes(30), now.toLocalDate().plusDays(1).atStartOfDay());
        return tables.findByActiveTrueOrderByIdAsc().stream().map(t -> {
            Optional<TableSession> session = t.getStatus() == RestaurantTable.Status.OCCUPIED
                    ? sessions.findFirstByDiningTableIdAndClearedAtIsNullOrderBySeatedAtDesc(t.getId()) : Optional.empty();
            ReservationDto next = upcoming.stream().filter(r -> r.getDiningTable().getId().equals(t.getId()))
                    .min(Comparator.comparing(Reservation::getStartAt))
                    .map(r -> ReservationDto.from(r, true)).orElse(null);
            return new TableView(t.getId(), t.getLabel(), t.getCapacity(), t.getZone(), t.getStatus(),
                    session.map(TableSession::getPartySize).orElse(null),
                    session.map(TableSession::getGuestName).orElse(null),
                    session.map(TableSession::getSeatedAt).orElse(null), next, t.getVersion());
        }).toList();
    }

    /**
     * Seats a walk-in party after checking capacity, that the table is free, and that it is not
     * reserved for someone arriving within the next 90 minutes.
     */
    @Transactional
    public TableView seatWalkIn(User staff, Long tableId, int partySize, String guestName, Long expectedVersion) {
        RestaurantTable t = tables.findById(tableId).orElseThrow(() -> ApiException.notFound("Table not found."));
        checkVersion(t, expectedVersion);
        if (partySize < 1 || partySize > t.getCapacity()) {
            throw ApiException.field("partySize", t.getLabel() + " seats up to " + t.getCapacity() + " guests.");
        }
        if (t.getStatus() != RestaurantTable.Status.AVAILABLE) {
            throw ApiException.conflict(t.getLabel() + " is already occupied.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        List<Reservation> clash = reservations.findOverlappingForTable(t.getId(), ReservationStatus.BLOCKING,
                now, now.plusMinutes(Reservation.DURATION_MINUTES));
        if (!clash.isEmpty()) {
            Reservation r = clash.get(0);
            throw ApiException.conflict(t.getLabel() + " is reserved at " + r.getStartAt().toLocalTime() + " ("
                    + r.getReference() + ", " + r.getGuestName() + "). Choose another table.");
        }
        occupy(t, partySize, guestName == null || guestName.isBlank() ? "Walk-in" : guestName.trim(), null, staff);
        return floor().stream().filter(v -> v.id().equals(tableId)).findFirst().orElseThrow();
    }

    /** Checks in a reservation and marks its table occupied. */
    @Transactional
    public ReservationDto seatReservation(User staff, Long reservationId) {
        Reservation r = reservations.findById(reservationId)
                .orElseThrow(() -> ApiException.notFound("Reservation not found."));
        if (r.getStatus() != ReservationStatus.CONFIRMED) {
            throw ApiException.conflict("Only confirmed reservations can be seated (current: " + r.getStatus() + ").");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!r.getStartAt().toLocalDate().equals(now.toLocalDate())) {
            throw ApiException.conflict("This reservation is for " + r.getStartAt().toLocalDate() + ", not today.");
        }
        RestaurantTable t = r.getDiningTable();
        if (t.getStatus() != RestaurantTable.Status.AVAILABLE) {
            throw ApiException.conflict(t.getLabel() + " is still occupied. Clear it before seating this reservation.");
        }
        occupy(t, r.getPartySize(), r.getGuestName(), r, staff);
        r.setStatus(ReservationStatus.SEATED);
        r.setUpdatedAt(clock.instant());
        if (r.getCustomer() != null) {
            notifications.notifyUser(r.getCustomer(), "reservation:" + r.getId() + ":SEATED", "Welcome to Crave",
                    "You're seated at " + t.getLabel() + ". Enjoy your meal!", "#/reservations");
        }
        return ReservationDto.from(r, false);
    }

    @Transactional
    public TableView clear(User staff, Long tableId, Long expectedVersion) {
        RestaurantTable t = tables.findById(tableId).orElseThrow(() -> ApiException.notFound("Table not found."));
        checkVersion(t, expectedVersion);
        if (t.getStatus() != RestaurantTable.Status.OCCUPIED) {
            throw ApiException.conflict(t.getLabel() + " is already available.");
        }
        sessions.findFirstByDiningTableIdAndClearedAtIsNullOrderBySeatedAtDesc(t.getId()).ifPresent(s -> {
            s.setClearedAt(clock.instant());
            if (s.getReservation() != null && s.getReservation().getStatus() == ReservationStatus.SEATED) {
                s.getReservation().setStatus(ReservationStatus.COMPLETED);
                s.getReservation().setEndAt(LocalDateTime.now(clock).isBefore(s.getReservation().getEndAt())
                        ? LocalDateTime.now(clock) : s.getReservation().getEndAt());
            }
        });
        t.setStatus(RestaurantTable.Status.AVAILABLE);
        audit.record(staff, "TABLE_CLEARED", t.getLabel());
        return floor().stream().filter(v -> v.id().equals(tableId)).findFirst().orElseThrow();
    }

    private void occupy(RestaurantTable t, int party, String guestName, Reservation r, User staff) {
        t.setStatus(RestaurantTable.Status.OCCUPIED);
        TableSession s = new TableSession();
        s.setDiningTable(t);
        s.setPartySize(party);
        s.setGuestName(guestName);
        s.setReservation(r);
        s.setSeatedAt(clock.instant());
        s.setSeatedBy(staff.getFullName());
        sessions.save(s);
        tables.saveAndFlush(t); // flush now so a concurrent seat attempt fails on the version check
    }

    private static void checkVersion(RestaurantTable t, Long expectedVersion) {
        if (expectedVersion != null && expectedVersion != t.getVersion()) {
            throw ApiException.conflict(t.getLabel() + " was just updated by someone else. The floor plan has been refreshed.");
        }
    }
}
