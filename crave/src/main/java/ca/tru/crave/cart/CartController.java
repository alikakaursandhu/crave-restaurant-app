package ca.tru.crave.cart;

import ca.tru.crave.cart.CartService.AddItem;
import ca.tru.crave.cart.CartService.CartDto;
import ca.tru.crave.cart.CartService.Fulfilment;
import ca.tru.crave.cart.CartService.UpdateItem;
import ca.tru.crave.user.CurrentUser;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService carts;
    private final CurrentUser currentUser;

    public CartController(CartService carts, CurrentUser currentUser) {
        this.carts = carts;
        this.currentUser = currentUser;
    }

    @GetMapping
    public CartDto view() {
        return carts.view(currentUser.get());
    }

    @PostMapping("/items")
    public CartDto add(@RequestBody AddItem req) {
        return carts.add(currentUser.get(), req);
    }

    @PatchMapping("/items/{lineId}")
    public CartDto update(@PathVariable Long lineId, @RequestBody UpdateItem req) {
        return carts.update(currentUser.get(), lineId, req);
    }

    @DeleteMapping("/items/{lineId}")
    public CartDto remove(@PathVariable Long lineId) {
        return carts.remove(currentUser.get(), lineId);
    }

    @DeleteMapping
    public CartDto clear() {
        return carts.clear(currentUser.get());
    }

    @PutMapping("/fulfilment")
    public CartDto fulfilment(@RequestBody Fulfilment req) {
        return carts.setFulfilment(currentUser.get(), req);
    }

    @PostMapping("/promo")
    public CartDto promo(@RequestBody Map<String, String> body) {
        return carts.applyPromo(currentUser.get(), body.get("code"));
    }

    @DeleteMapping("/promo")
    public CartDto removePromo() {
        return carts.applyPromo(currentUser.get(), null);
    }
}
