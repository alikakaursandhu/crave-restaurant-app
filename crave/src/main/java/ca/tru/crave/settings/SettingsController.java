package ca.tru.crave.settings;

import ca.tru.crave.settings.SettingsService.SettingsUpdate;
import ca.tru.crave.user.CurrentUser;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SettingsController {

    private final SettingsService settings;
    private final SettingsChangeRepository changes;
    private final CurrentUser currentUser;
    private final java.time.Clock clock;

    public SettingsController(SettingsService settings, SettingsChangeRepository changes, CurrentUser currentUser,
                              java.time.Clock clock) {
        this.settings = settings;
        this.changes = changes;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    public record SettingsDto(String restaurantName, String address, String phone, String email,
                              BigDecimal taxRatePercent, BigDecimal deliveryFee, BigDecimal minDeliverySubtotal,
                              LocalTime openTime, LocalTime closeTime, boolean acceptingOnlineOrders,
                              boolean autoConfirmOrders, int maxActiveDeliveriesPerRider, int estimatedPrepMinutes,
                              int estimatedDeliveryMinutes, String updatedBy, Instant updatedAt) {
        static SettingsDto from(RestaurantSettings s) {
            return new SettingsDto(s.getRestaurantName(), s.getAddress(), s.getPhone(), s.getEmail(),
                    s.getTaxRate().multiply(BigDecimal.valueOf(100)).stripTrailingZeros(), s.getDeliveryFee(),
                    s.getMinDeliverySubtotal(), s.getOpenTime(), s.getCloseTime(), s.isAcceptingOnlineOrders(),
                    s.isAutoConfirmOrders(), s.getMaxActiveDeliveriesPerRider(), s.getEstimatedPrepMinutes(),
                    s.getEstimatedDeliveryMinutes(), s.getUpdatedBy(), s.getUpdatedAt());
        }
    }

    /** Public restaurant information for guests (contact details, hours). */
    @GetMapping("/api/public/info")
    public Map<String, Object> publicInfo() {
        RestaurantSettings s = settings.get();
        LocalTime now = LocalTime.now(clock);
        return Map.of(
                "name", s.getRestaurantName(),
                "address", s.getAddress(),
                "phone", s.getPhone(),
                "email", s.getEmail(),
                "openTime", s.getOpenTime(),
                "closeTime", s.getCloseTime(),
                "openNow", settings.isOpenAt(now),
                "acceptingOnlineOrders", s.isAcceptingOnlineOrders(),
                "deliveryFee", s.getDeliveryFee(),
                "minDeliverySubtotal", s.getMinDeliverySubtotal());
    }

    @GetMapping("/api/manager/settings")
    public SettingsDto get() {
        return SettingsDto.from(settings.get());
    }

    @PutMapping("/api/manager/settings")
    public SettingsDto update(@Valid @RequestBody SettingsUpdate req) {
        return SettingsDto.from(settings.update(currentUser.get(), req));
    }

    @GetMapping("/api/manager/settings/history")
    public List<SettingsChange> history() {
        return changes.findTop50ByOrderByChangedAtDesc();
    }
}
