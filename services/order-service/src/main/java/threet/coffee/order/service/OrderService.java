package threet.coffee.order.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import threet.coffee.order.config.AuthUser;
import threet.coffee.order.config.InternalRequestGuard;
import threet.coffee.order.dto.OrderDtos.CreateOrderRequest;
import threet.coffee.order.dto.OrderDtos.OrderDto;
import threet.coffee.order.dto.OrderDtos.OrderItemRequest;
import threet.coffee.order.dto.OrderDtos.OrderPageResponse;
import threet.coffee.order.dto.OrderDtos.PaymentInfo;
import threet.coffee.order.dto.OrderDtos.PaymentStatusWebhookRequest;
import threet.coffee.order.dto.OrderDtos.RevenueSummary;
import threet.coffee.order.dto.OrderDtos.UpdateOrderStatusRequest;
import threet.coffee.order.entity.Order;
import threet.coffee.order.entity.OrderItem;
import threet.coffee.order.exception.OrderExceptions.OrderBadRequestException;
import threet.coffee.order.exception.OrderExceptions.OrderConflictException;
import threet.coffee.order.exception.OrderExceptions.OrderNotFoundException;
import threet.coffee.order.repository.OrderRepository;
import threet.coffee.order.repository.OrderSubmissionStore;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final java.time.ZoneId REPORT_ZONE = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_REVENUE_DAYS = 366;

    private final OrderRepository orderRepository;
    private final String paymentUrl;
    private final CatalogClient catalog;
    private final OrderSubmissionStore submissions;
    private final InternalRequestGuard internalGuard;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient paymentHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    public OrderService(
            OrderRepository orderRepository,
            CatalogClient catalog,
            OrderSubmissionStore submissions,
            InternalRequestGuard internalGuard,
            TransactionTemplate transactionTemplate,
            @Value("${app.services.payment-url:http://localhost:8085}") String paymentUrl) {
        this.orderRepository = orderRepository;
        this.catalog = catalog;
        this.submissions = submissions;
        this.internalGuard = internalGuard;
        this.transactionTemplate = transactionTemplate;
        this.paymentUrl = paymentUrl;
    }

    @Transactional
    public OrderDto createOrder(CreateOrderRequest req, AuthUser user, String requestKey) {
        if (user == null || user.id() == null) throw new AccessDeniedException("Authentication required");
        if (requestKey == null || !requestKey.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            throw new OrderBadRequestException("Mã gửi đơn không hợp lệ.");
        }
        String key = requestKey.toLowerCase(Locale.ROOT);
        String hash;
        try {
            hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(objectMapper.writeValueAsBytes(req)));
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot fingerprint order", ex);
        }
        Long existing = submissions.claim(user.id(), key, hash);
        if (existing != null) {
            Order existingOrder = orderRepository.findById(existing).orElseThrow();
            PaymentInfo info = "VIETQR".equalsIgnoreCase(existingOrder.getPaymentMethod())
                    ? fetchPaymentInfoSilently(existingOrder.getId(), null)
                    : null;
            return OrderDto.fromEntity(existingOrder, info);
        }
        if (req.items() == null || req.items().isEmpty()) {
            throw new OrderBadRequestException("Đơn hàng phải có ít nhất một món.");
        }

        List<OrderItemRequest> verifiedItems = verifyItems(req.items());
        long subtotal = verifiedItems.stream().mapToLong(item -> item.unitPrice() * item.quantity()).sum();

        long shippingFee = subtotal >= 200000L ? 0L : 15000L;
        long totalAmount = subtotal + shippingFee;

        String dateStr = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        String orderCode = "ORD-" + dateStr + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);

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

        for (OrderItemRequest itemReq : verifiedItems) {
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

        Order saved = orderRepository.saveAndFlush(order);
        submissions.complete(user.id(), key, saved.getId());
        log.info("Created order: orderCode={}, userId={}, total={}", orderCode, user.id(), totalAmount);

        PaymentInfo paymentInfo = callInitiatePayment(saved, true);
        return OrderDto.fromEntity(saved, paymentInfo);
    }

    private List<OrderItemRequest> verifyItems(List<OrderItemRequest> requested) {
        record Line(long productId, String options) {}
        var snapshots = new HashMap<Long, CatalogClient.ProductSnapshot>();
        var lines = new LinkedHashMap<Line, OrderItemRequest>();
        for (OrderItemRequest item : requested) {
            var product = snapshots.computeIfAbsent(item.productId(), catalog::availableProduct);
            if (item.unitPrice() != product.price()) throw new OrderConflictException("Giá món đã thay đổi. Vui lòng tải lại giỏ hàng và xác nhận giá mới.");
            var line = new Line(item.productId(), item.options());
            int quantity = item.quantity() + (lines.containsKey(line) ? lines.get(line).quantity() : 0);
            if (quantity > 99) throw new OrderBadRequestException("Số lượng tối đa cho mỗi món và ghi chú là 99.");
            lines.put(line, new OrderItemRequest(product.id(), product.name(), product.image(), product.category(), product.price(), quantity, item.options()));
        }
        return List.copyOf(lines.values());
    }

    @Transactional(readOnly = true)
    public OrderPageResponse getMyOrders(AuthUser user, int pageNumber, int size, String status, String search) {
        if (user == null || user.id() == null || user.id() <= 0) throw new AccessDeniedException("Authentication required");
        if (pageNumber < 0 || size < 1 || size > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid pagination");
        String normalizedStatus = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (normalizedStatus != null && !Set.of("PENDING", "CONFIRMED", "PREPARING", "SHIPPING", "COMPLETED", "CANCELLED").contains(normalizedStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order status");
        }
        String query = search == null || search.isBlank() ? null : search.trim();
        if (query != null && query.length() > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search is too long");
        if (query != null) query = query.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        var pageable = PageRequest.of(pageNumber, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        Page<Order> page = orderRepository.searchHistory(user.id(), normalizedStatus, query, pageable);
        if (!page.isEmpty()) orderRepository.fetchItemsForOrders(page.getContent().stream().map(Order::getId).toList());
        List<OrderDto> dtos = page.getContent().stream()
                .map(o -> OrderDto.fromEntity(o, null))
                .toList();
        return new OrderPageResponse(dtos, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    /**
     * Deadlock-free cancellation: checks state in a short read TX, cancels payOS outside TX,
     * then acquires PESSIMISTIC_WRITE in a short write TX to commit CANCELLED.
     */
    public OrderDto cancelOrder(Long orderId, AuthUser user) {
        if (user == null || user.id() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        record CancelCheck(boolean alreadyCancelled, boolean needsPaymentCancel) {}

        CancelCheck check = transactionTemplate.execute(status -> {
            Order order = orderRepository.findById(orderId)
                    .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng."));
            if (!order.getUserId().equals(user.id())) {
                throw new AccessDeniedException("Bạn không có quyền hủy đơn hàng này.");
            }
            if ("CANCELLED".equals(order.getStatus())) {
                return new CancelCheck(true, false);
            }
            if (!Set.of("PENDING", "CONFIRMED").contains(order.getStatus()) || !"UNPAID".equals(order.getPaymentStatus())) {
                throw new OrderConflictException("Chỉ được hủy đơn chưa thanh toán và chưa bắt đầu pha chế.");
            }
            return new CancelCheck(false, "VIETQR".equalsIgnoreCase(order.getPaymentMethod()));
        });

        if (check != null && check.alreadyCancelled()) {
            return transactionTemplate.execute(st -> OrderDto.fromEntity(orderRepository.findById(orderId).orElseThrow(), null));
        }

        if (check != null && check.needsPaymentCancel()) {
            callCancelPayment(orderId, "Khách hàng hủy đơn");
        }

        return transactionTemplate.execute(status -> {
            Order order = orderRepository.findByIdForUpdate(orderId)
                    .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng."));
            if (!order.getUserId().equals(user.id())) {
                throw new AccessDeniedException("Bạn không có quyền hủy đơn hàng này.");
            }
            if ("CANCELLED".equals(order.getStatus())) {
                return OrderDto.fromEntity(order, null);
            }
            if (!Set.of("PENDING", "CONFIRMED").contains(order.getStatus()) || !"UNPAID".equals(order.getPaymentStatus())) {
                throw new OrderConflictException("Chỉ được hủy đơn chưa thanh toán và chưa bắt đầu pha chế.");
            }
            order.setStatus("CANCELLED");
            return OrderDto.fromEntity(orderRepository.saveAndFlush(order), null);
        });
    }

    public OrderDto refreshPayment(Long orderId, AuthUser user) {
        Order order = transactionTemplate.execute(status -> {
            Order found = orderRepository.findById(orderId)
                    .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng #" + orderId));
            checkAccess(found, user);
            if (!"VIETQR".equalsIgnoreCase(found.getPaymentMethod())) {
                throw new OrderBadRequestException("Đơn hàng này không dùng phương thức VietQR.");
            }
            if (!"UNPAID".equalsIgnoreCase(found.getPaymentStatus())) {
                throw new OrderConflictException("Đơn hàng này đã được thanh toán.");
            }
            if (!Set.of("PENDING", "CONFIRMED", "PREPARING", "SHIPPING").contains(found.getStatus())) {
                throw new OrderConflictException("Không thể tạo lại mã QR cho đơn hàng ở trạng thái " + found.getStatus());
            }
            found.getItems().size();
            return found;
        });

        PaymentInfo refreshed = callInitiatePayment(order, false);
        return OrderDto.fromEntity(order, refreshed);
    }

    @Transactional(readOnly = true)
    public java.util.List<Long> completedOrderIds(long userId, long productId) {
        return orderRepository.completedOrderIds(userId, productId);
    }

    @Transactional(readOnly = true)
    public OrderDto getOrderById(Long orderId, AuthUser user, String bearer, boolean includePayment) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng #" + orderId));
        checkAccess(order, user);
        PaymentInfo paymentInfo = includePayment ? fetchPaymentInfoSilently(order.getId(), bearer) : null;
        return OrderDto.fromEntity(order, paymentInfo);
    }

    @Transactional(readOnly = true)
    public OrderDto getOrderByCode(String orderCode, AuthUser user) {
        Order order = orderRepository.findByOrderCode(orderCode)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng với mã " + orderCode));
        checkAccess(order, user);
        PaymentInfo paymentInfo = "VIETQR".equalsIgnoreCase(order.getPaymentMethod())
                ? fetchPaymentInfoSilently(order.getId(), null)
                : null;
        return OrderDto.fromEntity(order, paymentInfo);
    }

    @Transactional
    public void updatePaymentStatusWebhook(PaymentStatusWebhookRequest req) {
        Order order = null;
        if (req.orderId() != null) {
            order = orderRepository.findByIdForUpdate(req.orderId()).orElse(null);
        }
        if (order == null && req.orderCode() != null) {
            order = orderRepository.findByOrderCode(req.orderCode()).orElse(null);
            if (order != null) order = orderRepository.findByIdForUpdate(order.getId()).orElse(null);
        }
        if (order == null) {
            log.warn("Webhook received for unknown order: id={}, code={}", req.orderId(), req.orderCode());
            return;
        }
        if ("CANCELLED".equalsIgnoreCase(order.getStatus())) {
            log.error("PAID_AFTER_CANCEL conflict on webhook: orderCode={}, requestedStatus={}",
                    order.getOrderCode(), req.paymentStatus());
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
                .map(o -> OrderDto.fromEntity(o,
                        "VIETQR".equalsIgnoreCase(o.getPaymentMethod()) && "UNPAID".equalsIgnoreCase(o.getPaymentStatus())
                                ? fetchPaymentInfoSilently(o.getId(), null)
                                : null))
                .toList();
        return new OrderPageResponse(dtos, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    /** Revenue for the inclusive date range, with day boundaries taken in the shop's timezone. Both dates default to today. */
    @Transactional(readOnly = true)
    public RevenueSummary revenue(java.time.LocalDate from, java.time.LocalDate to) {
        java.time.LocalDate today = java.time.LocalDate.now(REPORT_ZONE);
        java.time.LocalDate start = from != null ? from : today;
        java.time.LocalDate end = to != null ? to : start.isAfter(today) ? start : today;
        if (end.isBefore(start)) throw new OrderBadRequestException("Ngày kết thúc phải sau hoặc bằng ngày bắt đầu.");
        if (java.time.temporal.ChronoUnit.DAYS.between(start, end) >= MAX_REVENUE_DAYS) {
            throw new OrderBadRequestException("Chỉ tính doanh thu tối đa " + MAX_REVENUE_DAYS + " ngày mỗi lần.");
        }
        var totals = orderRepository.revenueBetween(
                start.atStartOfDay(REPORT_ZONE).toInstant(), end.plusDays(1).atStartOfDay(REPORT_ZONE).toInstant());
        return new RevenueSummary(start, end, REPORT_ZONE.getId(), totals.getRevenue(), totals.getPaidOrders(), totals.getTotalOrders());
    }

    public OrderDto updateOrderStatus(Long orderId, UpdateOrderStatusRequest req) {
        String targetStatus = req.status().toUpperCase(Locale.ROOT);
        String targetPaymentStatus = req.paymentStatus() != null && !req.paymentStatus().isBlank()
                ? req.paymentStatus().trim().toUpperCase(Locale.ROOT)
                : null;
        if (targetPaymentStatus != null
                && !Set.of("UNPAID", "PAID", "FAILED", "REFUNDED").contains(targetPaymentStatus)) {
            throw new OrderBadRequestException("Trạng thái thanh toán không hợp lệ: " + targetPaymentStatus);
        }

        boolean shouldCancelPayment = Boolean.TRUE.equals(transactionTemplate.execute(st -> {
            Order order = orderRepository.findById(orderId)
                    .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng #" + orderId));
            if ("CANCELLED".equals(order.getStatus()) && !"CANCELLED".equals(targetStatus)) {
                throw new OrderConflictException("Đơn đã hủy không thể chuyển lại sang trạng thái đang xử lý.");
            }
            if ("CANCELLED".equals(targetStatus) && !"CANCELLED".equals(order.getStatus())
                    && "VIETQR".equalsIgnoreCase(order.getPaymentMethod())
                    && !"UNPAID".equalsIgnoreCase(order.getPaymentStatus())) {
                throw new OrderConflictException("Đơn hàng VietQR đã thanh toán, không thể chuyển sang đã hủy.");
            }
            if ("PAID".equalsIgnoreCase(order.getPaymentStatus()) && "UNPAID".equals(targetPaymentStatus)) {
                throw new OrderConflictException("Không thể đặt lại trạng thái chưa thanh toán cho đơn đã thanh toán.");
            }
            return "CANCELLED".equals(targetStatus)
                    && !"CANCELLED".equals(order.getStatus())
                    && "VIETQR".equalsIgnoreCase(order.getPaymentMethod())
                    && "UNPAID".equalsIgnoreCase(order.getPaymentStatus());
        }));

        if (shouldCancelPayment) {
            callCancelPayment(orderId, "Quản trị viên hủy đơn hàng");
        }

        Order saved = transactionTemplate.execute(st -> {
            Order order = orderRepository.findByIdForUpdate(orderId)
                    .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng #" + orderId));
            if ("CANCELLED".equals(order.getStatus()) && !"CANCELLED".equals(targetStatus)) {
                throw new OrderConflictException("Đơn đã hủy không thể chuyển lại sang trạng thái đang xử lý.");
            }
            if ("CANCELLED".equals(targetStatus) && !"CANCELLED".equals(order.getStatus())
                    && "VIETQR".equalsIgnoreCase(order.getPaymentMethod())
                    && !"UNPAID".equalsIgnoreCase(order.getPaymentStatus())) {
                throw new OrderConflictException("Đơn hàng VietQR đã thanh toán, không thể chuyển sang đã hủy.");
            }
            if ("PAID".equalsIgnoreCase(order.getPaymentStatus()) && "UNPAID".equals(targetPaymentStatus)) {
                throw new OrderConflictException("Không thể đặt lại trạng thái chưa thanh toán cho đơn đã thanh toán.");
            }
            order.setStatus(targetStatus);
            if (targetPaymentStatus != null) {
                order.setPaymentStatus(targetPaymentStatus);
            }
            order.getItems().size();
            return orderRepository.save(order);
        });

        log.info("Admin updated order status: orderCode={}, status={}, paymentStatus={}",
                saved.getOrderCode(), saved.getStatus(), saved.getPaymentStatus());
        return OrderDto.fromEntity(saved, null);
    }

    private void checkAccess(Order order, AuthUser user) {
        if (user == null || user.id() == null) throw new AccessDeniedException("Authentication required");
        boolean isAdmin = user.roles() != null && user.roles().stream().anyMatch(r -> r.equals("ADMIN") || r.equals("ROLE_ADMIN"));
        if (!isAdmin && !user.id().equals(order.getUserId())) {
            throw new AccessDeniedException("Bạn không có quyền truy cập đơn hàng này.");
        }
    }

    private PaymentInfo callInitiatePayment(Order order, boolean rollbackCompensateOnTimeout) {
        boolean isVietqr = "VIETQR".equalsIgnoreCase(order.getPaymentMethod());
        try {
            Map<String, Object> payload = Map.of(
                    "orderId", order.getId(),
                    "orderCode", order.getOrderCode(),
                    "userId", order.getUserId(),
                    "amount", order.getTotalAmount(),
                    "paymentMethod", order.getPaymentMethod()
            );

            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(URI.create(paymentUrl + "/api/payments/internal/initiate"))
                    .timeout(Duration.ofSeconds(9))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(objectMapper.writeValueAsBytes(payload)));
            if (!internalGuard.getInternalSecret().isBlank()) {
                reqBuilder.header(InternalRequestGuard.SECRET_HEADER, internalGuard.getInternalSecret());
            }

            HttpResponse<String> resp = paymentHttpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200 || resp.statusCode() == 201) {
                return parsePaymentInfo(resp.body());
            }
            if (resp.statusCode() == 409) {
                throw new OrderConflictException("Đơn hàng đã có giao dịch thanh toán hoặc trạng thái xung đột.");
            }
            log.warn("payment-service initiate returned HTTP {} for orderCode={}: {}",
                    resp.statusCode(), order.getOrderCode(), resp.body());
        } catch (OrderConflictException ex) {
            throw ex;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Could not initiate payment with payment-service for orderCode={}: {}", order.getOrderCode(), ex.getMessage());
            if (isVietqr && rollbackCompensateOnTimeout) {
                cancelPaymentBestEffort(order.getId(), "Hoàn tác đơn hàng do timeout khởi tạo thanh toán");
            }
        }

        if (isVietqr) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Không thể khởi tạo cổng thanh toán VietQR lúc này. Vui lòng thử lại sau.");
        }
        return null;
    }

    private void callCancelPayment(Long orderId, String reason) {
        try {
            HttpResponse<String> resp = sendCancelPaymentRequest(orderId, reason, Duration.ofSeconds(6));
            if (resp.statusCode() == 409) {
                throw new OrderConflictException("Đơn hàng đã được thanh toán trên payOS, không thể hủy.");
            }
            if (resp.statusCode() == 404 || (resp.statusCode() >= 200 && resp.statusCode() < 300)) {
                return;
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Không thể hủy giao dịch trên payOS (HTTP " + resp.statusCode() + "). Vui lòng thử lại.");
        } catch (OrderConflictException | ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Không thể kết nối cổng thanh toán để hủy giao dịch. Vui lòng thử lại.");
        }
    }

    private void cancelPaymentBestEffort(Long orderId, String reason) {
        try {
            sendCancelPaymentRequest(orderId, reason, Duration.ofSeconds(3));
        } catch (Exception ignored) {
        }
    }

    private HttpResponse<String> sendCancelPaymentRequest(Long orderId, String reason, Duration timeout) throws Exception {
        String json = objectMapper.writeValueAsString(Map.of("reason", reason));
        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(URI.create(paymentUrl + "/api/payments/internal/cancel/" + orderId))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (!internalGuard.getInternalSecret().isBlank()) {
            reqBuilder.header(InternalRequestGuard.SECRET_HEADER, internalGuard.getInternalSecret());
        }
        return paymentHttpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private PaymentInfo fetchPaymentInfoSilently(Long orderId, String bearer) {
        try {
            String url = bearer != null && !bearer.isBlank()
                    ? paymentUrl + "/api/payments/order/" + orderId
                    : paymentUrl + "/api/payments/internal/order/" + orderId;
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(3))
                    .GET();
            if (bearer != null && !bearer.isBlank()) {
                reqBuilder.header("Authorization", bearer);
            } else if (!internalGuard.getInternalSecret().isBlank()) {
                reqBuilder.header(InternalRequestGuard.SECRET_HEADER, internalGuard.getInternalSecret());
            }

            HttpResponse<String> resp = paymentHttpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                return parsePaymentInfo(resp.body());
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private PaymentInfo parsePaymentInfo(String json) throws Exception {
        Map<String, Object> resp = objectMapper.readValue(json, Map.class);
        Instant expiredAt = null;
        Object rawExp = resp.get("expiredAt");
        if (rawExp instanceof String s && !s.isBlank()) {
            try {
                expiredAt = Instant.parse(s);
            } catch (Exception ignored) {
            }
        }
        return new PaymentInfo(
                (String) resp.get("transactionCode"),
                (String) resp.get("status"),
                (String) resp.get("qrCode"),
                (String) resp.get("checkoutUrl"),
                (String) resp.get("vietqrUrl"),
                (String) resp.get("bankName"),
                (String) resp.get("accountNo"),
                (String) resp.get("accountName"),
                (String) resp.get("transferContent"),
                expiredAt
        );
    }
}
