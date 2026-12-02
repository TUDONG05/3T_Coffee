package threet.coffee.payment.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import threet.coffee.payment.config.AuthUser;
import threet.coffee.payment.config.InternalRequestGuard;
import threet.coffee.payment.dto.PaymentDtos.CancelPaymentRequest;
import threet.coffee.payment.dto.PaymentDtos.InitiatePaymentRequest;
import threet.coffee.payment.dto.PaymentDtos.PaymentSyncResponse;
import threet.coffee.payment.dto.PaymentDtos.PaymentTransactionResponse;
import threet.coffee.payment.service.PaymentService;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;
    private final InternalRequestGuard internalGuard;

    public PaymentController(PaymentService paymentService, InternalRequestGuard internalGuard) {
        this.paymentService = paymentService;
        this.internalGuard = internalGuard;
    }

    /**
     * Internal endpoint called by order-service to initiate transaction & payOS VietQR link.
     */
    @PostMapping("/internal/initiate")
    public ResponseEntity<PaymentTransactionResponse> initiatePayment(
            @Valid @RequestBody InitiatePaymentRequest request,
            HttpServletRequest httpRequest) {
        internalGuard.requireInternal(httpRequest);
        PaymentTransactionResponse resp = paymentService.initiatePayment(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(resp);
    }

    /**
     * Internal endpoint called by order-service to read payment details without a user bearer token.
     */
    @GetMapping("/internal/order/{orderId}")
    public ResponseEntity<PaymentTransactionResponse> getTransactionByOrderIdInternal(
            @PathVariable Long orderId,
            HttpServletRequest httpRequest) {
        internalGuard.requireInternal(httpRequest);
        return ResponseEntity.ok(paymentService.getTransactionByOrderIdInternal(orderId));
    }

    /**
     * Internal endpoint called by order-service when cancelling an unpaid order.
     */
    @PostMapping("/internal/cancel/{orderId}")
    public ResponseEntity<Void> cancelPaymentForOrder(
            @PathVariable Long orderId,
            @RequestBody(required = false) CancelPaymentRequest req,
            HttpServletRequest httpRequest) {
        internalGuard.requireInternal(httpRequest);
        paymentService.cancelPaymentForOrder(orderId, req != null ? req.reason() : null);
        return ResponseEntity.noContent().build();
    }

    /**
     * Public webhook receiver for payOS payment notifications (HMAC-SHA256 verified).
     */
    @PostMapping("/payos/webhook")
    public ResponseEntity<Map<String, Object>> handlePayosWebhook(@RequestBody Map<String, Object> payload) {
        return ResponseEntity.ok(paymentService.handlePayosWebhook(payload));
    }

    /**
     * Get transaction details by transaction code.
     */
    @GetMapping("/transaction/{transactionCode}")
    public ResponseEntity<PaymentTransactionResponse> getTransaction(
            @PathVariable String transactionCode,
            @AuthenticationPrincipal AuthUser user) {
        return ResponseEntity.ok(paymentService.getTransaction(transactionCode, user));
    }

    /**
     * Actively reconcile transaction status against payOS API and sync order-service if needed.
     */
    @PostMapping("/transaction/{transactionCode}/sync")
    public ResponseEntity<PaymentSyncResponse> syncTransaction(
            @PathVariable String transactionCode,
            @AuthenticationPrincipal AuthUser user) {
        return ResponseEntity.ok(paymentService.syncTransaction(transactionCode, user));
    }

    /**
     * Get latest payment transaction for an order ID.
     */
    @GetMapping("/order/{orderId}")
    public ResponseEntity<PaymentTransactionResponse> getTransactionByOrderId(
            @PathVariable Long orderId,
            @AuthenticationPrincipal AuthUser user) {
        return ResponseEntity.ok(paymentService.getTransactionByOrderId(orderId, user));
    }
}
