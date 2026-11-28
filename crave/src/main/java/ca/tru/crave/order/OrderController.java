package ca.tru.crave.order;

import ca.tru.crave.common.PageDto;
import ca.tru.crave.order.OrderDtos.CheckoutRequest;
import ca.tru.crave.order.OrderDtos.OrderDto;
import ca.tru.crave.order.OrderDtos.ReorderResult;
import ca.tru.crave.user.CurrentUser;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Customer-facing order endpoints. Every lookup is scoped to the signed-in customer. */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orders;
    private final CurrentUser currentUser;

    public OrderController(OrderService orders, CurrentUser currentUser) {
        this.orders = orders;
        this.currentUser = currentUser;
    }

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDto checkout(@RequestBody CheckoutRequest req) {
        return orders.checkout(currentUser.get(), req);
    }

    @GetMapping
    public PageDto<OrderDto> history(@RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "10") int size) {
        return orders.myOrders(currentUser.get(), page, size);
    }

    @GetMapping("/active")
    public List<OrderDto> active() {
        return orders.myActiveOrders(currentUser.get());
    }

    @GetMapping("/{id}")
    public OrderDto get(@PathVariable Long id) {
        return orders.myOrder(currentUser.get(), id);
    }

    @PostMapping("/{id}/cancel")
    public OrderDto cancel(@PathVariable Long id) {
        return orders.customerCancel(currentUser.get(), id);
    }

    @PostMapping("/{id}/reorder")
    public ReorderResult reorder(@PathVariable Long id) {
        return orders.reorder(currentUser.get(), id);
    }
}
