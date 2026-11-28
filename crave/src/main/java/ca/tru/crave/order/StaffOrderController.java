package ca.tru.crave.order;

import ca.tru.crave.order.OrderDtos.OrderDto;
import ca.tru.crave.order.OrderDtos.RiderLoad;
import ca.tru.crave.order.OrderDtos.StaffOrderRequest;
import ca.tru.crave.order.OrderDtos.StatusChange;
import ca.tru.crave.order.PaymentEnums.PaymentMethod;
import ca.tru.crave.user.CurrentUser;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Staff-side order endpoints. Fine-grained role rules are enforced again inside OrderService. */
@RestController
public class StaffOrderController {

    private final OrderService orders;
    private final CurrentUser currentUser;

    public StaffOrderController(OrderService orders, CurrentUser currentUser) {
        this.orders = orders;
        this.currentUser = currentUser;
    }

    @GetMapping("/api/staff/orders")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    public List<OrderDto> board(@RequestParam(defaultValue = "active") String scope) {
        return orders.serviceBoard(scope);
    }

    @GetMapping("/api/staff/orders/{id}")
    public OrderDto get(@PathVariable Long id) {
        return orders.staffView(currentUser.get(), id);
    }

    @PostMapping("/api/staff/orders")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDto create(@RequestBody StaffOrderRequest req) {
        return orders.staffCreate(currentUser.get(), req);
    }

    @PostMapping("/api/staff/orders/{id}/status")
    public OrderDto status(@PathVariable Long id, @RequestBody StatusChange req) {
        return orders.changeStatus(currentUser.get(), id, req);
    }

    @PostMapping("/api/staff/orders/{id}/assign-rider")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    public OrderDto assign(@PathVariable Long id, @RequestBody Map<String, Long> body) {
        return orders.assignRider(currentUser.get(), id, body.get("riderId"));
    }

    @PostMapping("/api/staff/orders/{id}/payment")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    public OrderDto payment(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return orders.collectPayment(currentUser.get(), id, PaymentMethod.valueOf(body.get("method")));
    }

    @PostMapping("/api/staff/orders/{id}/urgent")
    @PreAuthorize("hasAnyRole('SERVICE','KITCHEN','MANAGER')")
    public OrderDto urgent(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        return orders.setUrgent(currentUser.get(), id, Boolean.TRUE.equals(body.get("urgent")));
    }

    @GetMapping("/api/staff/riders")
    @PreAuthorize("hasAnyRole('SERVICE','MANAGER')")
    public List<RiderLoad> riders() {
        return orders.riders();
    }

    // Kitchen

    @GetMapping("/api/kitchen/tickets")
    public List<OrderDto> tickets() {
        return orders.kitchenTickets();
    }

    // Rider

    @GetMapping("/api/rider/deliveries")
    public List<OrderDto> deliveries() {
        return orders.riderDeliveries(currentUser.get());
    }

    @PostMapping("/api/rider/deliveries/{id}/failed")
    public OrderDto failed(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return orders.deliveryFailed(currentUser.get(), id, body.get("reason"));
    }
}
