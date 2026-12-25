package threet.coffee.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import threet.coffee.order.entity.Order;
import threet.coffee.order.entity.OrderItem;

public final class OrderDtos {
    private OrderDtos() {}

    public record OrderItemRequest(
            @NotNull(message = "Mã món không được để trống")
            @Positive
            Long productId,

            String productName,

            String productImage,

            String categoryName,

            @NotNull(message = "Đơn giá không được để trống")
            @Positive(message = "Đơn giá phải lớn hơn 0")
            Long unitPrice,

            @NotNull(message = "Số lượng không được để trống")
            @Positive(message = "Số lượng phải lớn hơn 0")
            @Max(99)
            Integer quantity,

            @Size(max = 500) String options
    ) {
        public OrderItemRequest { options = options == null || options.isBlank() ? null : options.trim(); }
    }

    public record CreateOrderRequest(
            @NotBlank(message = "Tên người nhận không được để trống")
            @Size(max = 120)
            String customerName,

            @NotBlank(message = "Số điện thoại không được để trống")
            @Pattern(regexp = "[0-9]{9,15}", message = "Số điện thoại phải gồm 9-15 chữ số")
            String customerPhone,

            @NotBlank(message = "Địa chỉ nhận hàng không được để trống")
            @Size(max = 500)
            String shippingAddress,

            @Size(max = 500) String notes,

            @NotBlank(message = "Phương thức thanh toán không được để trống")
            @Pattern(regexp = "COD|VIETQR")
            String paymentMethod,

            @NotEmpty(message = "Đơn hàng phải có ít nhất một món")
            @Size(max = 100)
            List<@NotNull @Valid OrderItemRequest> items
    ) {
        public CreateOrderRequest {
            customerName = customerName == null ? null : customerName.trim();
            customerPhone = customerPhone == null ? null : customerPhone.trim();
            shippingAddress = shippingAddress == null ? null : shippingAddress.trim();
            notes = notes == null || notes.isBlank() ? null : notes.trim();
            paymentMethod = paymentMethod == null ? null : paymentMethod.trim().toUpperCase(java.util.Locale.ROOT);
        }
    }

    public record OrderItemDto(
            Long id,
            Long productId,
            String productName,
            String productImage,
            String categoryName,
            Long unitPrice,
            Integer quantity,
            Long subtotal,
            String options
    ) {
        public static OrderItemDto fromEntity(OrderItem item) {
            return new OrderItemDto(
                    item.getId(),
                    item.getProductId(),
                    item.getProductName(),
                    item.getProductImage(),
                    item.getCategoryName(),
                    item.getUnitPrice(),
                    item.getQuantity(),
                    item.getSubtotal(),
                    item.getOptions()
            );
        }
    }

    public record PaymentInfo(
            String transactionCode,
            String status,
            String qrCode,
            String checkoutUrl,
            String vietqrUrl,
            String bankName,
            String accountNo,
            String accountName,
            String transferContent,
            Instant expiredAt
    ) {
        public PaymentInfo(String transactionCode, String status, String vietqrUrl,
                           String bankName, String accountNo, String accountName, String transferContent) {
            this(transactionCode, status, null, null, vietqrUrl, bankName, accountNo, accountName, transferContent, null);
        }
    }

    public record OrderDto(
            Long id,
            String orderCode,
            Long userId,
            String customerName,
            String customerPhone,
            String shippingAddress,
            String notes,
            String paymentMethod,
            String paymentStatus,
            String status,
            Long subtotal,
            Long shippingFee,
            Long totalAmount,
            List<OrderItemDto> items,
            PaymentInfo paymentInfo,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static OrderDto fromEntity(Order order, PaymentInfo paymentInfo) {
            List<OrderItemDto> itemDtos = order.getItems() != null
                    ? order.getItems().stream().map(OrderItemDto::fromEntity).toList()
                    : Collections.emptyList();
            return new OrderDto(
                    order.getId(),
                    order.getOrderCode(),
                    order.getUserId(),
                    order.getCustomerName(),
                    order.getCustomerPhone(),
                    order.getShippingAddress(),
                    order.getNotes(),
                    order.getPaymentMethod(),
                    order.getPaymentStatus(),
                    order.getStatus(),
                    order.getSubtotal(),
                    order.getShippingFee(),
                    order.getTotalAmount(),
                    itemDtos,
                    paymentInfo,
                    order.getCreatedAt(),
                    order.getUpdatedAt()
            );
        }
    }

    public record OrderPageResponse(
            List<OrderDto> content,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}

    public record UpdateOrderStatusRequest(
            @NotBlank(message = "Trạng thái đơn hàng không được để trống")
            String status,
            String paymentStatus
    ) {}

    public record PaymentStatusWebhookRequest(
            @NotNull Long orderId,
            String orderCode,
            @NotBlank String paymentStatus,
            String transactionCode
    ) {}

    public record RevenueSummary(
            java.time.LocalDate from,
            java.time.LocalDate to,
            String timezone,
            long revenue,
            long paidOrders,
            long totalOrders
    ) {}
}
