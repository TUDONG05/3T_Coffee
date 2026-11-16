package threet.coffee.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import threet.coffee.order.entity.Order;
import threet.coffee.order.entity.OrderItem;

public final class OrderDtos {
    private OrderDtos() {}

    public record OrderItemRequest(
            @NotNull(message = "Mã món không được để trống")
            Long productId,

            @NotBlank(message = "Tên món không được để trống")
            String productName,

            String productImage,

            String categoryName,

            @NotNull(message = "Đơn giá không được để trống")
            @Positive(message = "Đơn giá phải lớn hơn 0")
            Long unitPrice,

            @NotNull(message = "Số lượng không được để trống")
            @Positive(message = "Số lượng phải lớn hơn 0")
            Integer quantity,

            String options
    ) {}

    public record CreateOrderRequest(
            @NotBlank(message = "Tên người nhận không được để trống")
            String customerName,

            @NotBlank(message = "Số điện thoại không được để trống")
            String customerPhone,

            @NotBlank(message = "Địa chỉ nhận hàng không được để trống")
            String shippingAddress,

            String notes,

            @NotBlank(message = "Phương thức thanh toán không được để trống")
            String paymentMethod,

            @NotEmpty(message = "Đơn hàng phải có ít nhất một món")
            List<@Valid OrderItemRequest> items
    ) {}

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
            String vietqrUrl,
            String bankName,
            String accountNo,
            String accountName,
            String transferContent
    ) {}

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
}
