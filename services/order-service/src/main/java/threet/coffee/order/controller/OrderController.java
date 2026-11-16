package threet.coffee.order.controller;

import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import threet.coffee.order.config.AuthUser;
import threet.coffee.order.dto.OrderDtos.CreateOrderRequest;
import threet.coffee.order.dto.OrderDtos.OrderDto;
import threet.coffee.order.dto.OrderDtos.OrderPageResponse;
import threet.coffee.order.dto.OrderDtos.PaymentStatusWebhookRequest;
import threet.coffee.order.dto.OrderDtos.UpdateOrderStatusRequest;
import threet.coffee.order.service.OrderService;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /**
     * Create a new order. Requires authentication.
     */
    @PostMapping
    public ResponseEntity<OrderDto> createOrder(
            @Valid @RequestBody CreateOrderRequest request,
            @AuthenticationPrincipal AuthUser user) {
        OrderDto order = orderService.createOrder(request, user);
        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }

    /**
     * Get current user's order history.
     */
    @GetMapping("/my")
    public ResponseEntity<OrderPageResponse> getMyOrders(
            @AuthenticationPrincipal AuthUser user,
            @PageableDefault(size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        OrderPageResponse resp = orderService.getMyOrders(user, pageable);
        return ResponseEntity.ok(resp);
    }

    /**
     * Get order details by order ID.
     */
    @GetMapping("/{id}")
    public ResponseEntity<OrderDto> getOrderById(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUser user) {
        OrderDto order = orderService.getOrderById(id, user);
        return ResponseEntity.ok(order);
    }

    /**
     * Get order details by order code.
     */
    @GetMapping("/code/{orderCode}")
    public ResponseEntity<OrderDto> getOrderByCode(
            @PathVariable String orderCode,
            @AuthenticationPrincipal AuthUser user) {
        OrderDto order = orderService.getOrderByCode(orderCode, user);
        return ResponseEntity.ok(order);
    }

    /**
     * Webhook endpoint called by payment-service to update payment status.
     */
    @PostMapping("/webhook/payment-status")
    public ResponseEntity<Void> paymentStatusWebhook(@RequestBody PaymentStatusWebhookRequest req) {
        orderService.updatePaymentStatusWebhook(req);
        return ResponseEntity.noContent().build();
    }

    /**
     * Admin: search & filter orders.
     */
    @GetMapping("/admin")
    public ResponseEntity<OrderPageResponse> searchAdminOrders(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        OrderPageResponse resp = orderService.searchAdminOrders(status, search, pageable);
        return ResponseEntity.ok(resp);
    }

    /**
     * Admin: update order fulfillment status and payment status.
     */
    @PutMapping("/{id}/status")
    public ResponseEntity<OrderDto> updateOrderStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateOrderStatusRequest req) {
        OrderDto updated = orderService.updateOrderStatus(id, req);
        return ResponseEntity.ok(updated);
    }
}
