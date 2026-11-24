package threet.coffee.cart.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import threet.coffee.cart.service.CartService;

@RestController
@RequestMapping("/api/cart")
public class CartController {
    private final CartService carts;
    public CartController(CartService carts) { this.carts = carts; }
    public record Add(@Positive long productId, @Min(1) @Max(99) int quantity, @Size(max=500) String options) {}
    public record Quantity(@Min(1) @Max(99) int quantity) {}
    public record Consume(@Positive long orderId) {}
    @GetMapping public CartService.Cart get(@AuthenticationPrincipal Long user) { return carts.get(user); }
    @PostMapping("/items") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void add(@AuthenticationPrincipal Long user, @Valid @RequestBody Add body) { carts.add(user, body.productId, body.quantity, body.options); }
    @PutMapping("/items/{id}") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void update(@AuthenticationPrincipal Long user, @PathVariable long id, @Valid @RequestBody Quantity body) { carts.update(user, id, body.quantity); }
    @DeleteMapping("/items/{id}") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Long user, @PathVariable long id) { carts.remove(user, id); }
    @DeleteMapping @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void clear(@AuthenticationPrincipal Long user) { carts.clear(user); }
    @PostMapping("/consume") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void consume(@AuthenticationPrincipal Long user, @Valid @RequestBody Consume body, @RequestHeader("Authorization") String bearer) { carts.consume(user, body.orderId, bearer); }
}
