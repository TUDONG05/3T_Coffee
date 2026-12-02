package threet.coffee.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import threet.coffee.payment.entity.PaymentTransaction;

public final class PaymentDtos {
    private PaymentDtos() {}

    public record InitiatePaymentRequest(
            @NotNull(message = "Mã đơn hàng không được để trống")
            Long orderId,

            @NotBlank(message = "Mã đơn hàng không được để trống")
            String orderCode,

            @NotNull(message = "Mã người dùng không được để trống")
            Long userId,

            @NotNull(message = "Số tiền không được để trống")
            @Positive(message = "Số tiền thanh toán phải lớn hơn 0")
            Long amount,

            @NotBlank(message = "Phương thức thanh toán không được để trống")
            String paymentMethod
    ) {}

    public record PaymentTransactionResponse(
            Long id,
            String transactionCode,
            Long orderId,
            String orderCode,
            Long userId,
            Long amount,
            String paymentMethod,
            String status,
            String qrCode,
            String checkoutUrl,
            String vietqrUrl,
            String bankName,
            String accountNo,
            String accountName,
            String transferContent,
            Instant expiredAt,
            Instant paidAt,
            Instant createdAt
    ) {
        public static PaymentTransactionResponse fromEntity(PaymentTransaction tx) {
            return new PaymentTransactionResponse(
                    tx.getId(),
                    tx.getTransactionCode(),
                    tx.getOrderId(),
                    tx.getOrderCode(),
                    tx.getUserId(),
                    tx.getAmount(),
                    tx.getPaymentMethod(),
                    tx.getStatus(),
                    tx.getQrCode(),
                    tx.getCheckoutUrl(),
                    tx.getVietqrUrl(),
                    tx.getBankName(),
                    tx.getAccountNo(),
                    tx.getAccountName(),
                    tx.getTransferContent(),
                    tx.getExpiredAt(),
                    tx.getPaidAt(),
                    tx.getCreatedAt()
            );
        }
    }

    public record PaymentWebhookNotification(
            Long orderId,
            String orderCode,
            String paymentStatus,
            String transactionCode
    ) {}

    public record PaymentSyncResponse(
            boolean paid,
            String status,
            String message,
            PaymentTransactionResponse transaction
    ) {}

    public record PaymentConfirmResponse(
            boolean success,
            String message,
            PaymentTransactionResponse transaction
    ) {}
}
