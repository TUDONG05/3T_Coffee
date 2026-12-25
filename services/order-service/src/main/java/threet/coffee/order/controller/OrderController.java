package threet.coffee.order.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import threet.coffee.order.config.AuthUser;
import threet.coffee.order.config.InternalRequestGuard;
import threet.coffee.order.dto.OrderDtos.CreateOrderRequest;
import threet.coffee.order.dto.OrderDtos.OrderDto;
import threet.coffee.order.dto.OrderDtos.OrderPageResponse;
import threet.coffee.order.dto.OrderDtos.PaymentStatusWebhookRequest;
import threet.coffee.order.dto.OrderDtos.RevenueSummary;
import threet.coffee.order.dto.OrderDtos.UpdateOrderStatusRequest;
import threet.coffee.order.service.OrderService;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;
    private final InternalRequestGuard internalGuard;

    public OrderController(OrderService orderService, InternalRequestGuard internalGuard) {
        this.orderService = orderService;
        this.internalGuard = internalGuard;
    }

    /**
     * Create a new order. Requires authentication.
     */
    @PostMapping
    public ResponseEntity<OrderDto> createOrder(
            @Valid @RequestBody CreateOrderRequest request,
            @AuthenticationPrincipal AuthUser user,
            @RequestHeader("Idempotency-Key") String requestKey) {
        OrderDto order = orderService.createOrder(request, user, requestKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }

    /**
     * Get current user's order history.
     */
    @GetMapping("/my")
    public ResponseEntity<OrderPageResponse> getMyOrders(
            @AuthenticationPrincipal AuthUser user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search) {
        OrderPageResponse resp = orderService.getMyOrders(user, page, size, status, search);
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<OrderDto> cancelOrder(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return ResponseEntity.ok(orderService.cancelOrder(id, user));
    }

    /**
     * Refresh / re-issue expired VietQR link for an unpaid active order.
     */
    @PostMapping("/{id}/payment/refresh")
    public ResponseEntity<OrderDto> refreshPayment(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return ResponseEntity.ok(orderService.refreshPayment(id, user));
    }

    /**
     * Get order details by order ID.
     */
    @GetMapping("/{id}")
    public ResponseEntity<OrderDto> getOrderById(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUser user,
            @RequestParam(defaultValue = "true") boolean includePayment,
            @RequestHeader(value = "Authorization", required = false) String bearer) {
        OrderDto order = orderService.getOrderById(id, user, bearer, includePayment);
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
     * Internal lookup used by catalog-service: which of this user's completed orders contain the product?
     */
    @GetMapping("/internal/purchases")
    public java.util.Map<String, java.util.List<Long>> purchased(
            @RequestParam long userId,
            @RequestParam long productId,
            HttpServletRequest httpRequest) {
        internalGuard.requireInternal(httpRequest);
        return java.util.Map.of("orderIds", orderService.completedOrderIds(userId, productId));
    }

    /**
     * Webhook endpoint called by payment-service to update payment status.
     */
    @PostMapping("/webhook/payment-status")
    public ResponseEntity<Void> paymentStatusWebhook(
            @Valid @RequestBody PaymentStatusWebhookRequest req,
            HttpServletRequest httpRequest) {
        internalGuard.requireInternal(httpRequest);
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
     * Admin: revenue (paid, not cancelled) for an inclusive date range; both dates default to today.
     */
    @GetMapping("/admin/revenue")
    public ResponseEntity<RevenueSummary> revenue(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        return ResponseEntity.ok(orderService.revenue(from, to));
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
