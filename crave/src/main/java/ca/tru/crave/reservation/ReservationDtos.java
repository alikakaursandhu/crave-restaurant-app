package ca.tru.crave.reservation;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class ReservationDtos {

    private ReservationDtos() {
    }

    public record Slot(LocalTime time, boolean available) {
    }

    public record Availability(LocalDate date, int partySize, List<Slot> slots, LocalDate firstDate, LocalDate lastDate) {
    }

    public record ReservationRequest(LocalDate date, LocalTime time, Integer partySize,
                                     RestaurantTable.Zone seatingPreference, String notes, String idempotencyKey,
                                     String guestName, String phone) {
    }

    public record ReservationDto(Long id, String reference, LocalDate date, LocalTime time, LocalTime endTime,
                                 int partySize, String tableLabel, RestaurantTable.Zone tableZone,
                                 RestaurantTable.Zone seatingPreference, String notes, ReservationStatus status,
                                 String guestName, String phone, boolean canCancel, Instant createdAt) {
        public static ReservationDto from(Reservation r, boolean canCancel) {
            return new ReservationDto(r.getId(), r.getReference(), r.getStartAt().toLocalDate(),
                    r.getStartAt().toLocalTime(), r.getEndAt().toLocalTime(), r.getPartySize(),
                    r.getDiningTable().getLabel(), r.getDiningTable().getZone(), r.getSeatingPreference(), r.getNotes(),
                    r.getStatus(), r.getGuestName(), r.getPhone(), canCancel, r.getCreatedAt());
        }
    }

    public record TableView(Long id, String label, int capacity, RestaurantTable.Zone zone,
                            RestaurantTable.Status status, Integer partySize, String guestName, Instant seatedAt,
                            ReservationDto nextReservation, long version) {
    }

    public record SeatRequest(Integer partySize, String guestName, Long expectedVersion) {
    }
}
