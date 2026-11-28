package ca.tru.crave.settings;

import ca.tru.crave.audit.AuditService;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.reservation.Reservation;
import ca.tru.crave.reservation.ReservationRepository;
import ca.tru.crave.reservation.ReservationStatus;
import ca.tru.crave.user.User;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SettingsService {

    private final RestaurantSettingsRepository repository;
    private final SettingsChangeRepository changes;
    private final ReservationRepository reservations;
    private final AuditService audit;
    private final Clock clock;

    public SettingsService(RestaurantSettingsRepository repository, SettingsChangeRepository changes,
                           ReservationRepository reservations, AuditService audit, Clock clock) {
        this.repository = repository;
        this.changes = changes;
        this.reservations = reservations;
        this.audit = audit;
        this.clock = clock;
    }

    public record SettingsUpdate(
            @NotBlank @Size(max = 80) String restaurantName,
            @NotBlank @Size(max = 200) String address,
            @NotBlank @Size(max = 20) String phone,
            @NotBlank @Email @Size(max = 120) String email,
            @NotNull @DecimalMin(value = "0.0", message = "Tax rate cannot be negative.")
            @DecimalMax(value = "25.0", message = "Tax rate must be 25% or less.") BigDecimal taxRatePercent,
            @NotNull @DecimalMin(value = "0.0") @DecimalMax(value = "50.0") BigDecimal deliveryFee,
            @NotNull @DecimalMin(value = "0.0") @DecimalMax(value = "500.0") BigDecimal minDeliverySubtotal,
            @NotNull LocalTime openTime,
            @NotNull LocalTime closeTime,
            boolean acceptingOnlineOrders,
            boolean autoConfirmOrders,
            @Min(1) @Max(5) int maxActiveDeliveriesPerRider,
            @Min(5) @Max(120) int estimatedPrepMinutes,
            @Min(5) @Max(120) int estimatedDeliveryMinutes) {
    }

    @Transactional(readOnly = true)
    public RestaurantSettings get() {
        return repository.findById(RestaurantSettings.SINGLETON_ID)
                .orElseThrow(() -> new IllegalStateException("Restaurant settings have not been initialised"));
    }

    /**
     * Applies new settings. Every changed field is recorded with the manager's name and time.
     * Opening hours cannot be changed in a way that conflicts with confirmed reservations;
     * tax/fee changes never touch existing orders because orders store their own totals.
     */
    @Transactional
    public RestaurantSettings update(User manager, SettingsUpdate req) {
        if (!req.closeTime().isAfter(req.openTime().plusHours(2))) {
            throw ApiException.field("closeTime", "Closing time must be at least 2 hours after opening time.");
        }
        RestaurantSettings s = get();
        List<Reservation> conflicts = reservations
                .findByStatusAndStartAtGreaterThanEqualOrderByStartAtAsc(ReservationStatus.CONFIRMED,
                        LocalDateTime.now(clock))
                .stream()
                .filter(r -> r.getStartAt().toLocalTime().isBefore(req.openTime())
                        || r.getEndAt().toLocalTime().isAfter(req.closeTime())
                        || !r.getEndAt().toLocalDate().equals(r.getStartAt().toLocalDate()))
                .toList();
        if (!conflicts.isEmpty()) {
            throw ApiException.conflict("These hours conflict with " + conflicts.size()
                    + " confirmed reservation(s), e.g. " + conflicts.get(0).getReference() + " on "
                    + conflicts.get(0).getStartAt().toLocalDate() + " at " + conflicts.get(0).getStartAt().toLocalTime()
                    + ". Move or cancel them first.");
        }

        BigDecimal newTax = req.taxRatePercent().divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        List<SettingsChange> log = new ArrayList<>();
        String by = manager.getFullName();
        var now = clock.instant();
        track(log, "restaurantName", s.getRestaurantName(), req.restaurantName().trim(), by, now);
        track(log, "address", s.getAddress(), req.address().trim(), by, now);
        track(log, "phone", s.getPhone(), req.phone().trim(), by, now);
        track(log, "email", s.getEmail(), req.email().trim(), by, now);
        track(log, "taxRate", pct(s.getTaxRate()), pct(newTax), by, now);
        track(log, "deliveryFee", s.getDeliveryFee().toPlainString(), req.deliveryFee().setScale(2, RoundingMode.HALF_UP).toPlainString(), by, now);
        track(log, "minDeliverySubtotal", s.getMinDeliverySubtotal().toPlainString(), req.minDeliverySubtotal().setScale(2, RoundingMode.HALF_UP).toPlainString(), by, now);
        track(log, "openTime", s.getOpenTime().toString(), req.openTime().toString(), by, now);
        track(log, "closeTime", s.getCloseTime().toString(), req.closeTime().toString(), by, now);
        track(log, "acceptingOnlineOrders", String.valueOf(s.isAcceptingOnlineOrders()), String.valueOf(req.acceptingOnlineOrders()), by, now);
        track(log, "autoConfirmOrders", String.valueOf(s.isAutoConfirmOrders()), String.valueOf(req.autoConfirmOrders()), by, now);
        track(log, "maxActiveDeliveriesPerRider", String.valueOf(s.getMaxActiveDeliveriesPerRider()), String.valueOf(req.maxActiveDeliveriesPerRider()), by, now);
        track(log, "estimatedPrepMinutes", String.valueOf(s.getEstimatedPrepMinutes()), String.valueOf(req.estimatedPrepMinutes()), by, now);
        track(log, "estimatedDeliveryMinutes", String.valueOf(s.getEstimatedDeliveryMinutes()), String.valueOf(req.estimatedDeliveryMinutes()), by, now);

        if (log.isEmpty()) {
            return s;
        }
        s.setRestaurantName(req.restaurantName().trim());
        s.setAddress(req.address().trim());
        s.setPhone(req.phone().trim());
        s.setEmail(req.email().trim());
        s.setTaxRate(newTax);
        s.setDeliveryFee(req.deliveryFee().setScale(2, RoundingMode.HALF_UP));
        s.setMinDeliverySubtotal(req.minDeliverySubtotal().setScale(2, RoundingMode.HALF_UP));
        s.setOpenTime(req.openTime());
        s.setCloseTime(req.closeTime());
        s.setAcceptingOnlineOrders(req.acceptingOnlineOrders());
        s.setAutoConfirmOrders(req.autoConfirmOrders());
        s.setMaxActiveDeliveriesPerRider(req.maxActiveDeliveriesPerRider());
        s.setEstimatedPrepMinutes(req.estimatedPrepMinutes());
        s.setEstimatedDeliveryMinutes(req.estimatedDeliveryMinutes());
        s.setUpdatedBy(by);
        s.setUpdatedAt(now);
        changes.saveAll(log);
        audit.record(manager, "SETTINGS_UPDATED", log.size() + " field(s): "
                + String.join(", ", log.stream().map(SettingsChange::getField).toList()));
        return s;
    }

    private static String pct(BigDecimal rate) {
        return rate.multiply(BigDecimal.valueOf(100)).stripTrailingZeros().toPlainString() + "%";
    }

    private static void track(List<SettingsChange> log, String field, String oldValue, String newValue,
                              String by, java.time.Instant at) {
        if (!Objects.equals(oldValue, newValue)) {
            log.add(new SettingsChange(field, oldValue, newValue, by, at));
        }
    }

    public boolean isOpenAt(LocalTime time) {
        RestaurantSettings s = get();
        return !time.isBefore(s.getOpenTime()) && time.isBefore(s.getCloseTime());
    }
}
