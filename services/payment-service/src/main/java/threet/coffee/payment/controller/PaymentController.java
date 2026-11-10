package threet.coffee.payment.controller;

import jakarta.validation.Valid;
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
import threet.coffee.payment.dto.PaymentDtos.InitiatePaymentRequest;
import threet.coffee.payment.dto.PaymentDtos.PaymentConfirmResponse;
import threet.coffee.payment.dto.PaymentDtos.PaymentTransactionResponse;
import threet.coffee.payment.service.PaymentService;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /**
     * Internal endpoint or client endpoint to initiate transaction for an order.
     */
    @PostMapping("/internal/initiate")
    public ResponseEntity<PaymentTransactionResponse> initiatePayment(@Valid @RequestBody InitiatePaymentRequest request) {
        PaymentTransactionResponse resp = paymentService.initiatePayment(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(resp);
    }

    /**
     * Get transaction details by transaction code.
     */
    @GetMapping("/transaction/{transactionCode}")
    public ResponseEntity<PaymentTransactionResponse> getTransaction(
            @PathVariable String transactionCode,
            @AuthenticationPrincipal AuthUser user) {
        PaymentTransactionResponse resp = paymentService.getTransaction(transactionCode, user);
        return ResponseEntity.ok(resp);
    }

    /**
     * Get latest payment transaction for an order ID.
     */
    @GetMapping("/order/{orderId}")
    public ResponseEntity<PaymentTransactionResponse> getTransactionByOrderId(
            @PathVariable Long orderId,
            @AuthenticationPrincipal AuthUser user) {
        PaymentTransactionResponse resp = paymentService.getTransactionByOrderId(orderId, user);
        return ResponseEntity.ok(resp);
    }

    /**
     * Simulates VietQR transfer success (or sandbox payment completion).
     * Triggers order service status update to PAID.
     */
    @PostMapping("/{transactionCode}/confirm-mock")
    public ResponseEntity<PaymentConfirmResponse> confirmPaymentMock(
            @PathVariable String transactionCode,
            @AuthenticationPrincipal AuthUser user) {
        PaymentConfirmResponse resp = paymentService.confirmPayment(transactionCode, user);
        return ResponseEntity.ok(resp);
    }

    /**
     * Webhook callback for payment gateway / VietQR notification.
     */
    @PostMapping("/callback")
    public ResponseEntity<PaymentConfirmResponse> handleCallback(@RequestBody @Valid PaymentCallbackPayload payload) {
        PaymentConfirmResponse resp = paymentService.confirmPayment(payload.transactionCode(), null);
        return ResponseEntity.ok(resp);
    }

    public record PaymentCallbackPayload(String transactionCode) {}
}
