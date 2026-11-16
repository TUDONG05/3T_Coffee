package threet.coffee.order.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.order.config.AuthUser;
import threet.coffee.order.dto.OrderDtos.CreateOrderRequest;
import threet.coffee.order.dto.OrderDtos.OrderDto;
import threet.coffee.order.dto.OrderDtos.OrderItemRequest;
import threet.coffee.order.dto.OrderDtos.OrderPageResponse;
import threet.coffee.order.dto.OrderDtos.PaymentInfo;
import threet.coffee.order.dto.OrderDtos.PaymentStatusWebhookRequest;
import threet.coffee.order.dto.OrderDtos.UpdateOrderStatusRequest;
import threet.coffee.order.entity.Order;
import threet.coffee.order.entity.OrderItem;
import threet.coffee.order.exception.OrderExceptions.OrderBadRequestException;
import threet.coffee.order.exception.OrderExceptions.OrderNotFoundException;
import threet.coffee.order.repository.OrderRepository;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orderRepository;
    private final String paymentUrl;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public OrderService(
            OrderRepository orderRepository,
            @Value("${app.services.payment-url:http://localhost:8085}") String paymentUrl) {
        this.orderRepository = orderRepository;
        this.paymentUrl = paymentUrl;
    }

    @Transactional
    public OrderDto createOrder(CreateOrderRequest req, AuthUser user) {
        if (req.items() == null || req.items().isEmpty()) {
            throw new OrderBadRequestException("Đơn hàng phải có ít nhất một món.");
        }

        long subtotal = 0L;
        for (OrderItemRequest item : req.items()) {
            if (item.unitPrice() <= 0 || item.quantity() <= 0) {
                throw new OrderBadRequestException("Giá và số lượng món phải lớn hơn 0.");
            }
            subtotal += item.unitPrice() * item.quantity();
        }

        // Free shipping for orders >= 200,000 VND, otherwise 15,000 VND
        long shippingFee = subtotal >= 200000L ? 0L : 15000L;
        long totalAmount = subtotal + shippingFee;

        String dateStr = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        String orderCode = "ORD-" + dateStr + "-" + (int) (Math.random() * 9000 + 1000);

        String paymentMethod = req.paymentMethod().toUpperCase();
        String initialStatus = "VIETQR".equals(paymentMethod) ? "PENDING" : "CONFIRMED";

        Order order = new Order();
        order.setOrderCode(orderCode);
        order.setUserId(user.id());
        order.setCustomerName(req.customerName());
        order.setCustomerPhone(req.customerPhone());
        order.setShippingAddress(req.shippingAddress());
        order.setNotes(req.notes());
        order.setPaymentMethod(paymentMethod);
        order.setPaymentStatus("UNPAID");
        order.setStatus(initialStatus);
        order.setSubtotal(subtotal);
        order.setShippingFee(shippingFee);
        order.setTotalAmount(totalAmount);

        for (OrderItemRequest itemReq : req.items()) {
            OrderItem item = new OrderItem();
            item.setProductId(itemReq.productId());
            item.setProductName(itemReq.productName());
            item.setProductImage(itemReq.productImage());
            item.setCategoryName(itemReq.categoryName());
            item.setUnitPrice(itemReq.unitPrice());
            item.setQuantity(itemReq.quantity());
            item.setSubtotal(itemReq.unitPrice() * itemReq.quantity());
            item.setOptions(itemReq.options());
            order.addItem(item);
        }

        Order saved = orderRepository.save(order);
        log.info("Created order: orderCode={}, userId={}, total={}", orderCode, user.id(), totalAmount);

        // Initiate payment transaction with payment-service
        PaymentInfo paymentInfo = callInitiatePayment(saved);

        return OrderDto.fromEntity(saved, paymentInfo);
    }

    @Transactional(readOnly = true)
    public OrderPageResponse getMyOrders(AuthUser user, Pageable pageable) {
        Page<Order> page = orderRepository.findByUserId(user.id(), pageable);
        List<OrderDto> dtos = page.getContent().stream()
                .map(o -> OrderDto.fromEntity(o, fetchPaymentInfoSilently(o.getId())))
                .toList();
        return new OrderPageResponse(dtos, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Transactional(readOnly = true)
    public OrderDto getOrderById(Long orderId, AuthUser user) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng #" + orderId));
        checkAccess(order, user);
        PaymentInfo paymentInfo = fetchPaymentInfoSilently(order.getId());
        return OrderDto.fromEntity(order, paymentInfo);
    }

    @Transactional(readOnly = true)
    public OrderDto getOrderByCode(String orderCode, AuthUser user) {
        Order order = orderRepository.findByOrderCode(orderCode)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng với mã " + orderCode));
        checkAccess(order, user);
        PaymentInfo paymentInfo = fetchPaymentInfoSilently(order.getId());
        return OrderDto.fromEntity(order, paymentInfo);
    }

    @Transactional
    public void updatePaymentStatusWebhook(PaymentStatusWebhookRequest req) {
        Order order = null;
        if (req.orderId() != null) {
            order = orderRepository.findById(req.orderId()).orElse(null);
        }
        if (order == null && req.orderCode() != null) {
            order = orderRepository.findByOrderCode(req.orderCode()).orElse(null);
        }
        if (order == null) {
            log.warn("Webhook received for unknown order: id={}, code={}", req.orderId(), req.orderCode());
            return;
        }

        order.setPaymentStatus(req.paymentStatus());
        if ("PAID".equalsIgnoreCase(req.paymentStatus()) && "PENDING".equalsIgnoreCase(order.getStatus())) {
            order.setStatus("CONFIRMED");
        }
        orderRepository.save(order);
        log.info("Updated order payment status via webhook: orderCode={}, status={}", order.getOrderCode(), req.paymentStatus());
    }

    @Transactional(readOnly = true)
    public OrderPageResponse searchAdminOrders(String status, String search, Pageable pageable) {
        Page<Order> page = orderRepository.searchAdmin(
                status != null && !status.isBlank() ? status : null,
                search != null && !search.isBlank() ? search.trim() : null,
                pageable
        );
        List<OrderDto> dtos = page.getContent().stream()
                .map(o -> OrderDto.fromEntity(o, fetchPaymentInfoSilently(o.getId())))
                .toList();
        return new OrderPageResponse(dtos, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Transactional
    public OrderDto updateOrderStatus(Long orderId, UpdateOrderStatusRequest req) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng #" + orderId));

        order.setStatus(req.status().toUpperCase());
        if (req.paymentStatus() != null && !req.paymentStatus().isBlank()) {
            order.setPaymentStatus(req.paymentStatus().toUpperCase());
        }

        Order saved = orderRepository.save(order);
        log.info("Admin updated order status: orderCode={}, status={}, paymentStatus={}",
                saved.getOrderCode(), saved.getStatus(), saved.getPaymentStatus());
        return OrderDto.fromEntity(saved, fetchPaymentInfoSilently(saved.getId()));
    }

    private void checkAccess(Order order, AuthUser user) {
        if (user == null) return;
        boolean isAdmin = user.roles() != null && user.roles().stream().anyMatch(r -> r.contains("ADMIN"));
        if (!isAdmin && !user.id().equals(order.getUserId())) {
            throw new AccessDeniedException("Bạn không có quyền truy cập đơn hàng này.");
        }
    }

    private PaymentInfo callInitiatePayment(Order order) {
        try {
            Map<String, Object> payload = Map.of(
                    "orderId", order.getId(),
                    "orderCode", order.getOrderCode(),
                    "userId", order.getUserId(),
                    "amount", order.getTotalAmount(),
                    "paymentMethod", order.getPaymentMethod()
            );

            URI uri = URI.create(paymentUrl + "/api/payments/internal/initiate");
            HttpURLConnection conn = (HttpURLConnection) uri.toURL().openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(4000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");

            byte[] jsonBytes = objectMapper.writeValueAsBytes(payload);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBytes);
            }

            if (conn.getResponseCode() == 200 || conn.getResponseCode() == 201) {
                try (InputStream in = conn.getInputStream()) {
                    Map<String, Object> resp = objectMapper.readValue(in, Map.class);
                    return new PaymentInfo(
                            (String) resp.get("transactionCode"),
                            (String) resp.get("status"),
                            (String) resp.get("vietqrUrl"),
                            (String) resp.get("bankName"),
                            (String) resp.get("accountNo"),
                            (String) resp.get("accountName"),
                            (String) resp.get("transferContent")
                    );
                }
            }
        } catch (Exception ex) {
            log.warn("Could not initiate payment with payment-service: {}", ex.getMessage());
        }

        // Fallback for VietQR in case payment-service is momentarily starting up
        if ("VIETQR".equalsIgnoreCase(order.getPaymentMethod())) {
            String memo = "3T " + order.getOrderCode().replace("-", "");
            String encodedMemo = URLEncoder.encode(memo, StandardCharsets.UTF_8);
            String encodedName = URLEncoder.encode("CONG TY 3T COFFEE", StandardCharsets.UTF_8);
            String qrUrl = String.format("https://img.vietqr.io/image/MB-0388888888-compact.png?amount=%d&addInfo=%s&accountName=%s",
                    order.getTotalAmount(), encodedMemo, encodedName);
            return new PaymentInfo("TXN" + System.currentTimeMillis(), "PENDING", qrUrl, "MB", "0388888888", "CONG TY 3T COFFEE", memo);
        }

        return null;
    }

    private PaymentInfo fetchPaymentInfoSilently(Long orderId) {
        try {
            URI uri = URI.create(paymentUrl + "/api/payments/order/" + orderId);
            HttpURLConnection conn = (HttpURLConnection) uri.toURL().openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(1000);
            conn.setReadTimeout(2000);
            if (conn.getResponseCode() == 200) {
                try (InputStream in = conn.getInputStream()) {
                    Map<String, Object> resp = objectMapper.readValue(in, Map.class);
                    return new PaymentInfo(
                            (String) resp.get("transactionCode"),
                            (String) resp.get("status"),
                            (String) resp.get("vietqrUrl"),
                            (String) resp.get("bankName"),
                            (String) resp.get("accountNo"),
                            (String) resp.get("accountName"),
                            (String) resp.get("transferContent")
                    );
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
