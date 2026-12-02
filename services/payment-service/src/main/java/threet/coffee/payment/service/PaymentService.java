package threet.coffee.payment.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import threet.coffee.payment.config.AuthUser;
import threet.coffee.payment.config.InternalRequestGuard;
import threet.coffee.payment.config.PayosProperties;
import threet.coffee.payment.dto.PaymentDtos.InitiatePaymentRequest;
import threet.coffee.payment.dto.PaymentDtos.PaymentSyncResponse;
import threet.coffee.payment.dto.PaymentDtos.PaymentTransactionResponse;
import threet.coffee.payment.dto.PaymentDtos.PaymentWebhookNotification;
import threet.coffee.payment.entity.PaymentTransaction;
import threet.coffee.payment.exception.PaymentExceptions.PaymentBadRequestException;
import threet.coffee.payment.exception.PaymentExceptions.PaymentConflictException;
import threet.coffee.payment.exception.PaymentExceptions.PaymentGatewayException;
import threet.coffee.payment.exception.PaymentExceptions.PaymentNotFoundException;
import threet.coffee.payment.exception.PaymentExceptions.PaymentUnauthorizedException;
import threet.coffee.payment.repository.PaymentTransactionRepository;
import threet.coffee.payment.service.PayosClient.PayosPaymentLinkData;
import threet.coffee.payment.service.PayosClient.PayosPaymentStatusData;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final Map<String, String> BANK_BINS = Map.ofEntries(
            Map.entry("970422", "MB Bank"),
            Map.entry("970415", "VietinBank"),
            Map.entry("970436", "Vietcombank"),
            Map.entry("970418", "BIDV"),
            Map.entry("970405", "Agribank"),
            Map.entry("970407", "Techcombank"),
            Map.entry("970432", "VPBank"),
            Map.entry("970423", "TPBank"),
            Map.entry("970416", "ACB"),
            Map.entry("970403", "Sacombank"),
            Map.entry("970441", "VIB"),
            Map.entry("970443", "SHB"),
            Map.entry("970448", "OCB"),
            Map.entry("970437", "HDBank"),
            Map.entry("970426", "MSB"),
            Map.entry("970454", "BVBank")
    );

    private final PaymentTransactionRepository transactionRepository;
    private final TransactionTemplate transactionTemplate;
    private final PayosClient payosClient;
    private final PayosProperties payosProperties;
    private final InternalRequestGuard internalGuard;
    private final String orderUrl;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient internalHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();
    private final AtomicInteger orderCodeSeq = new AtomicInteger(0);
    private final ReentrantLock[] initiateLocks = createStripedLocks(256);

    public PaymentService(
            PaymentTransactionRepository transactionRepository,
            TransactionTemplate transactionTemplate,
            PayosClient payosClient,
            PayosProperties payosProperties,
            InternalRequestGuard internalGuard,
            @Value("${app.services.order-url:http://localhost:8084}") String orderUrl) {
        this.transactionRepository = transactionRepository;
        this.transactionTemplate = transactionTemplate;
        this.payosClient = payosClient;
        this.payosProperties = payosProperties;
        this.internalGuard = internalGuard;
        this.orderUrl = orderUrl;
    }

    private static ReentrantLock[] createStripedLocks(int size) {
        ReentrantLock[] locks = new ReentrantLock[size];
        for (int i = 0; i < size; i++) {
            locks[i] = new ReentrantLock();
        }
        return locks;
    }

    public PaymentTransactionResponse initiatePayment(InitiatePaymentRequest req) {
        if (req.amount() <= 0) {
            throw new PaymentBadRequestException("Số tiền thanh toán phải lớn hơn 0");
        }

        String method = req.paymentMethod().trim().toUpperCase();
        if (!"VIETQR".equals(method)) {
            return initiateOfflinePayment(req, method);
        }

        ReentrantLock lock = initiateLocks[Math.floorMod(req.orderId(), initiateLocks.length)];
        lock.lock();
        try {
            return initiateVietqrPayment(req);
        } finally {
            lock.unlock();
        }
    }

    private PaymentTransactionResponse initiateVietqrPayment(InitiatePaymentRequest req) {
        // Step 1: Inspect existing transaction inside a short DB read transaction
        PaymentTransaction existing = transactionTemplate.execute(status ->
                transactionRepository.findTopByOrderIdOrderByCreatedAtDescIdDesc(req.orderId()).orElse(null));

        if (existing != null) {
            if ("SUCCESS".equalsIgnoreCase(existing.getStatus())) {
                throw new PaymentConflictException("Đơn hàng này đã được thanh toán.");
            }
            if ("PENDING".equalsIgnoreCase(existing.getStatus())
                    && existing.getAmount().equals(req.amount())
                    && "VIETQR".equalsIgnoreCase(existing.getPaymentMethod())
                    && existing.getQrCode() != null && !existing.getQrCode().isBlank()
                    && (existing.getExpiredAt() == null || existing.getExpiredAt().isAfter(Instant.now().plusSeconds(30)))) {
                return PaymentTransactionResponse.fromEntity(existing);
            }

            // Old link is expired or stale: verify against payOS & cancel before creating a new link
            if ("PENDING".equalsIgnoreCase(existing.getStatus()) && existing.getPayosOrderCode() != null) {
                PayosPaymentStatusData remoteStatus = queryPayosStatusSafely(existing.getPayosOrderCode());
                if (remoteStatus != null && "PAID".equalsIgnoreCase(remoteStatus.status())) {
                    PaymentTransaction paidTx = markPaidAndSync(existing.getId());
                    throw new PaymentConflictException("Đơn hàng #" + paidTx.getOrderCode() + " đã được thanh toán trước đó.");
                }
                payosClient.cancelPaymentLink(existing.getPayosOrderCode(), "Tạo lại mã VietQR mới");
                Long expiredId = existing.getId();
                transactionTemplate.executeWithoutResult(st -> transactionRepository.findByIdForUpdate(expiredId)
                        .ifPresent(tx -> {
                            if ("PENDING".equalsIgnoreCase(tx.getStatus())) {
                                tx.setStatus("EXPIRED");
                                tx.setCancelledAt(Instant.now());
                                tx.setCancellationReason("Mã QR cũ đã hết hạn, tạo mã mới");
                                transactionRepository.save(tx);
                            }
                        }));
            }
        }

        // Step 2: Call payOS HTTP API outside any DB transaction
        long payosOrderCode = generateUniquePayosOrderCode();
        String description = buildBankDescription(req.orderCode());
        Instant expiredAt = Instant.now().plus(Math.max(1, payosProperties.getExpireMinutes()), ChronoUnit.MINUTES);

        PayosPaymentLinkData linkData = payosClient.createPaymentLink(
                payosOrderCode,
                req.amount(),
                description,
                expiredAt.getEpochSecond()
        );

        // Step 3: Persist new transaction in a short DB write transaction
        String transactionCode = "TXN" + System.currentTimeMillis() + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        PaymentTransaction saved = transactionTemplate.execute(status -> {
            PaymentTransaction tx = new PaymentTransaction();
            tx.setTransactionCode(transactionCode);
            tx.setOrderId(req.orderId());
            tx.setOrderCode(req.orderCode());
            tx.setUserId(req.userId());
            tx.setAmount(req.amount());
            tx.setPaymentMethod("VIETQR");
            tx.setStatus("PENDING");
            tx.setProvider("PAYOS");
            tx.setPayosOrderCode(linkData.orderCode());
            tx.setPaymentLinkId(linkData.paymentLinkId());
            tx.setQrCode(linkData.qrCode());
            tx.setCheckoutUrl(linkData.checkoutUrl());
            tx.setVietqrUrl(null);
            tx.setBankName(resolveBankName(linkData.bin()));
            tx.setAccountNo(linkData.accountNumber());
            tx.setAccountName(linkData.accountName());
            tx.setTransferContent(linkData.description());
            tx.setExpiredAt(expiredAt);
            tx.setOrderSynced(false);
            return transactionRepository.save(tx);
        });

        log.info("payOS payment link created: txCode={}, orderCode={}, payosOrderCode={}, amount={}",
                transactionCode, req.orderCode(), payosOrderCode, req.amount());
        return PaymentTransactionResponse.fromEntity(saved);
    }

    private PaymentTransactionResponse initiateOfflinePayment(InitiatePaymentRequest req, String method) {
        PaymentTransaction saved = transactionTemplate.execute(status -> {
            Optional<PaymentTransaction> existing = transactionRepository.findTopByOrderIdOrderByCreatedAtDescIdDesc(req.orderId());
            if (existing.isPresent() && "PENDING".equalsIgnoreCase(existing.get().getStatus())
                    && method.equalsIgnoreCase(existing.get().getPaymentMethod())) {
                return existing.get();
            }
            PaymentTransaction tx = new PaymentTransaction();
            tx.setTransactionCode("TXN" + System.currentTimeMillis() + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
            tx.setOrderId(req.orderId());
            tx.setOrderCode(req.orderCode());
            tx.setUserId(req.userId());
            tx.setAmount(req.amount());
            tx.setPaymentMethod(method);
            tx.setStatus("PENDING");
            tx.setProvider("OFFLINE");
            tx.setOrderSynced(false);
            return transactionRepository.save(tx);
        });
        return PaymentTransactionResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public PaymentTransactionResponse getTransaction(String transactionCode, AuthUser user) {
        PaymentTransaction tx = transactionRepository.findByTransactionCode(transactionCode)
                .orElseThrow(() -> new PaymentNotFoundException("Không tìm thấy giao dịch với mã: " + transactionCode));
        checkAccess(tx, user);
        return PaymentTransactionResponse.fromEntity(tx);
    }

    @Transactional(readOnly = true)
    public PaymentTransactionResponse getTransactionByOrderId(Long orderId, AuthUser user) {
        PaymentTransaction tx = transactionRepository.findTopByOrderIdOrderByCreatedAtDescIdDesc(orderId)
                .orElseThrow(() -> new PaymentNotFoundException("Không tìm thấy giao dịch cho đơn hàng #" + orderId));
        checkAccess(tx, user);
        return PaymentTransactionResponse.fromEntity(tx);
    }

    @Transactional(readOnly = true)
    public PaymentTransactionResponse getTransactionByOrderIdInternal(Long orderId) {
        PaymentTransaction tx = transactionRepository.findTopByOrderIdOrderByCreatedAtDescIdDesc(orderId)
                .orElseThrow(() -> new PaymentNotFoundException("Không tìm thấy giao dịch cho đơn hàng #" + orderId));
        return PaymentTransactionResponse.fromEntity(tx);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> handlePayosWebhook(Map<String, Object> payload) {
        if (payload == null) {
            throw new PaymentBadRequestException("Payload webhook không hợp lệ.");
        }
        Object rawData = payload.get("data");
        String signature = payload.get("signature") instanceof String s ? s : null;
        if (!(rawData instanceof Map<?, ?> dataMap)) {
            throw new PaymentBadRequestException("Thiếu đối tượng data trong webhook.");
        }
        Map<String, Object> data = (Map<String, Object>) dataMap;

        if (!PayosSignatureUtil.verifyWebhookSignature(data, signature, payosProperties.getChecksumKey())) {
            log.warn("Rejected payOS webhook with invalid signature");
            throw new PaymentUnauthorizedException("Chữ ký webhook payOS không hợp lệ.");
        }

        // Valid signature verified. Check payOS status codes.
        boolean topSuccess = Boolean.TRUE.equals(payload.get("success"));
        String topCode = payload.get("code") != null ? String.valueOf(payload.get("code")) : "";
        String dataCode = data.get("code") != null ? String.valueOf(data.get("code")) : "";

        Object rawOrderCode = data.get("orderCode");
        if (!(rawOrderCode instanceof Number orderCodeNum)) {
            throw new PaymentBadRequestException("Thiếu orderCode hợp lệ trong webhook.");
        }
        long payosOrderCode = orderCodeNum.longValue();

        // payOS dashboard webhook verification ping often uses orderCode 123.
        if (payosOrderCode == 123L && transactionRepository.findByPayosOrderCode(123L).isEmpty()) {
            log.info("Accepted signed payOS dashboard verification ping (orderCode=123)");
            return Map.of("success", true, "message", "Webhook verified");
        }

        if (!topSuccess || !"00".equals(topCode) || !"00".equals(dataCode)) {
            log.info("Ignored non-success payOS webhook: orderCode={}, topSuccess={}, topCode={}, dataCode={}",
                    payosOrderCode, topSuccess, topCode, dataCode);
            return Map.of("success", true, "message", "Ignored non-paid status");
        }

        Object rawAmount = data.get("amount");
        if (!(rawAmount instanceof Number amountNum)) {
            throw new PaymentBadRequestException("Thiếu amount hợp lệ trong webhook.");
        }
        long webhookAmount = amountNum.longValue();

        record WebhookStateResult(PaymentTransaction tx, boolean needsOrderSync, String note) {}

        WebhookStateResult result = transactionTemplate.execute(status -> {
            PaymentTransaction tx = transactionRepository.findByPayosOrderCodeForUpdate(payosOrderCode)
                    .orElse(null);
            if (tx == null) {
                log.warn("payOS webhook for unknown payosOrderCode={}", payosOrderCode);
                return new WebhookStateResult(null, false, "Unknown transaction");
            }
            if (tx.getAmount().longValue() != webhookAmount) {
                log.error("Amount mismatch on payOS webhook: expected={}, actual={}, payosOrderCode={}",
                        tx.getAmount(), webhookAmount, payosOrderCode);
                throw new PaymentBadRequestException("Số tiền webhook không khớp với giao dịch.");
            }
            if ("CANCELLED".equalsIgnoreCase(tx.getStatus())
                    || "EXPIRED".equalsIgnoreCase(tx.getStatus())
                    || "PAID_AFTER_CANCEL".equalsIgnoreCase(tx.getStatus())) {
                recordPaidAfterCancel(tx, "Nhận thanh toán sau khi giao dịch đã hủy/hết hạn (" + webhookAmount + " VND) — cần hoàn tiền thủ công.");
                return new WebhookStateResult(tx, false, "PAID_AFTER_CANCEL");
            }
            if ("SUCCESS".equalsIgnoreCase(tx.getStatus())) {
                return new WebhookStateResult(tx, !tx.isOrderSynced(), "Already SUCCESS");
            }

            tx.setStatus("SUCCESS");
            tx.setPaidAt(Instant.now());
            PaymentTransaction saved = transactionRepository.save(tx);
            return new WebhookStateResult(saved, true, "Marked SUCCESS");
        });

        if (result != null && result.tx() != null && result.needsOrderSync()) {
            notifyOrderServiceAndMarkSynced(result.tx());
        }

        return Map.of("success", true);
    }

    public PaymentSyncResponse syncTransaction(String transactionCode, AuthUser user) {
        PaymentTransaction tx = transactionTemplate.execute(status -> {
            PaymentTransaction found = transactionRepository.findByTransactionCode(transactionCode)
                    .orElseThrow(() -> new PaymentNotFoundException("Không tìm thấy giao dịch: " + transactionCode));
            checkAccess(found, user);
            return found;
        });

        if ("PENDING".equalsIgnoreCase(tx.getStatus())
                && "VIETQR".equalsIgnoreCase(tx.getPaymentMethod())
                && tx.getPayosOrderCode() != null) {
            PayosPaymentStatusData remote = payosClient.getPaymentLinkInfo(tx.getPayosOrderCode());
            String remoteStatus = remote.status() != null ? remote.status().toUpperCase() : "PENDING";

            if ("PAID".equals(remoteStatus)) {
                if (remote.amountPaid() < tx.getAmount()) {
                    throw new PaymentBadRequestException("Số tiền đã chuyển chưa đủ (" + remote.amountPaid() + "/" + tx.getAmount() + " VND).");
                }
                tx = markPaidAndSync(tx.getId());
            } else if ("CANCELLED".equals(remoteStatus) || "EXPIRED".equals(remoteStatus)) {
                Long txId = tx.getId();
                tx = transactionTemplate.execute(status -> {
                    PaymentTransaction locked = transactionRepository.findByIdForUpdate(txId).orElseThrow();
                    if ("PENDING".equalsIgnoreCase(locked.getStatus())) {
                        locked.setStatus(remoteStatus);
                        if ("CANCELLED".equals(remoteStatus)) {
                            locked.setCancelledAt(Instant.now());
                        }
                        return transactionRepository.save(locked);
                    }
                    return locked;
                });
            }
        } else if ("SUCCESS".equalsIgnoreCase(tx.getStatus()) && !tx.isOrderSynced()) {
            tx = notifyOrderServiceAndMarkSynced(tx);
        }

        boolean paid = "SUCCESS".equalsIgnoreCase(tx.getStatus());
        String msg = switch (tx.getStatus().toUpperCase()) {
            case "SUCCESS" -> "Thanh toán thành công!";
            case "CANCELLED" -> "Giao dịch đã bị hủy.";
            case "EXPIRED" -> "Mã thanh toán đã hết hạn.";
            case "PAID_AFTER_CANCEL" -> "Thanh toán đến sau khi đơn đã hủy — đang chờ đối soát hoàn tiền.";
            default -> "Đang chờ xác nhận chuyển khoản từ ngân hàng.";
        };
        return new PaymentSyncResponse(paid, tx.getStatus(), msg, PaymentTransactionResponse.fromEntity(tx));
    }

    public void cancelPaymentForOrder(Long orderId, String reason) {
        PaymentTransaction existing = transactionTemplate.execute(status ->
                transactionRepository.findTopByOrderIdOrderByCreatedAtDescIdDesc(orderId).orElse(null));
        if (existing == null) {
            return;
        }

        if ("SUCCESS".equalsIgnoreCase(existing.getStatus()) || "PAID_AFTER_CANCEL".equalsIgnoreCase(existing.getStatus())) {
            if ("SUCCESS".equalsIgnoreCase(existing.getStatus()) && !existing.isOrderSynced()) {
                notifyOrderServiceAndMarkSynced(existing);
            }
            throw new PaymentConflictException("Đơn hàng đã được thanh toán, không thể hủy.");
        }

        if ("CANCELLED".equalsIgnoreCase(existing.getStatus()) || "EXPIRED".equalsIgnoreCase(existing.getStatus())) {
            return;
        }

        if ("VIETQR".equalsIgnoreCase(existing.getPaymentMethod()) && existing.getPayosOrderCode() != null) {
            PayosPaymentStatusData remote = queryPayosStatusSafely(existing.getPayosOrderCode());
            if (remote != null && "PAID".equalsIgnoreCase(remote.status())) {
                markPaidAndSync(existing.getId());
                throw new PaymentConflictException("Đơn hàng đã được thanh toán trên payOS, không thể hủy.");
            }
            try {
                payosClient.cancelPaymentLink(existing.getPayosOrderCode(), reason, false);
            } catch (PaymentGatewayException ex) {
                PayosPaymentStatusData recheck = queryPayosStatusSafely(existing.getPayosOrderCode());
                if (recheck != null && "PAID".equalsIgnoreCase(recheck.status())) {
                    markPaidAndSync(existing.getId());
                    throw new PaymentConflictException("Đơn hàng đã được thanh toán trên payOS, không thể hủy.");
                }
                if (recheck == null || (!"CANCELLED".equalsIgnoreCase(recheck.status())
                        && !"EXPIRED".equalsIgnoreCase(recheck.status()))) {
                    throw ex;
                }
            }
        }

        Long txId = existing.getId();
        transactionTemplate.executeWithoutResult(status -> transactionRepository.findByIdForUpdate(txId).ifPresent(tx -> {
            if ("SUCCESS".equalsIgnoreCase(tx.getStatus()) || "PAID_AFTER_CANCEL".equalsIgnoreCase(tx.getStatus())) {
                throw new PaymentConflictException("Đơn hàng đã được thanh toán, không thể hủy.");
            }
            if (!"CANCELLED".equalsIgnoreCase(tx.getStatus())) {
                tx.setStatus("CANCELLED");
                tx.setCancelledAt(Instant.now());
                tx.setCancellationReason(reason != null && !reason.isBlank() ? reason : "Đơn hàng đã bị hủy");
                transactionRepository.save(tx);
            }
        }));
    }

    private PaymentTransaction markPaidAndSync(Long txId) {
        PaymentTransaction updated = transactionTemplate.execute(status -> {
            PaymentTransaction tx = transactionRepository.findByIdForUpdate(txId)
                    .orElseThrow(() -> new PaymentNotFoundException("Không tìm thấy giao dịch."));
            if ("CANCELLED".equalsIgnoreCase(tx.getStatus())
                    || "EXPIRED".equalsIgnoreCase(tx.getStatus())
                    || "PAID_AFTER_CANCEL".equalsIgnoreCase(tx.getStatus())) {
                return recordPaidAfterCancel(tx, "Nhận thanh toán sau khi giao dịch đã hủy/hết hạn — cần hoàn tiền thủ công.");
            }
            if (!"SUCCESS".equalsIgnoreCase(tx.getStatus())) {
                tx.setStatus("SUCCESS");
                tx.setPaidAt(Instant.now());
                return transactionRepository.save(tx);
            }
            return tx;
        });

        if ("SUCCESS".equalsIgnoreCase(updated.getStatus()) && !updated.isOrderSynced()) {
            return notifyOrderServiceAndMarkSynced(updated);
        }
        return updated;
    }

    private PaymentTransaction recordPaidAfterCancel(PaymentTransaction tx, String note) {
        tx.setStatus("PAID_AFTER_CANCEL");
        if (tx.getPaidAt() == null) {
            tx.setPaidAt(Instant.now());
        }
        tx.setReconciliationNote(note);
        PaymentTransaction saved = transactionRepository.save(tx);
        log.error("Late payment received for cancelled/expired transaction: txCode={}, orderId={}",
                saved.getTransactionCode(), saved.getOrderId());
        return saved;
    }

    private PaymentTransaction notifyOrderServiceAndMarkSynced(PaymentTransaction tx) {
        notifyOrderService(tx);
        Long txId = tx.getId();
        return transactionTemplate.execute(status -> {
            PaymentTransaction locked = transactionRepository.findByIdForUpdate(txId).orElse(tx);
            locked.setOrderSynced(true);
            return transactionRepository.save(locked);
        });
    }

    private void notifyOrderService(PaymentTransaction tx) {
        try {
            PaymentWebhookNotification payload = new PaymentWebhookNotification(
                    tx.getOrderId(),
                    tx.getOrderCode(),
                    "PAID",
                    tx.getTransactionCode()
            );
            String json = objectMapper.writeValueAsString(payload);
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(URI.create(orderUrl + "/api/orders/webhook/payment-status"))
                    .timeout(Duration.ofSeconds(4))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json));
            if (!internalGuard.getInternalSecret().isBlank()) {
                reqBuilder.header(InternalRequestGuard.SECRET_HEADER, internalGuard.getInternalSecret());
            }

            HttpResponse<String> response = internalHttpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new PaymentGatewayException("order-service webhook trả về HTTP " + response.statusCode());
            }
            log.info("Notified order-service about payment: orderId={}, responseCode={}", tx.getOrderId(), response.statusCode());
        } catch (PaymentGatewayException ex) {
            throw ex;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new PaymentGatewayException("Không thể đồng bộ trạng thái thanh toán sang order-service: " + ex.getMessage(), ex);
        }
    }

    private PayosPaymentStatusData queryPayosStatusSafely(long payosOrderCode) {
        try {
            return payosClient.getPaymentLinkInfo(payosOrderCode);
        } catch (Exception ex) {
            log.warn("Could not query payOS status for orderCode={}: {}", payosOrderCode, ex.getMessage());
            return null;
        }
    }

    private long generateUniquePayosOrderCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            long seconds = Instant.now().getEpochSecond();
            int seq = Math.floorMod(orderCodeSeq.getAndIncrement(), 1000);
            int rnd = ThreadLocalRandom.current().nextInt(100, 999);
            long candidate = seconds * 1_000_000L + (seq * 1000L) + rnd;
            if (candidate > 0 && candidate < 9_007_199_254_740_991L
                    && transactionRepository.findByPayosOrderCode(candidate).isEmpty()) {
                return candidate;
            }
        }
        return Instant.now().toEpochMilli();
    }

    private String buildBankDescription(String orderCode) {
        String clean = orderCode == null ? "" : orderCode.replace("ORD-", "").replace("-", "");
        String desc = "3T " + clean;
        return desc.length() > 25 ? desc.substring(0, 25) : desc;
    }

    private String resolveBankName(String bin) {
        if (bin == null || bin.isBlank()) {
            return "";
        }
        return BANK_BINS.getOrDefault(bin.trim(), "Ngân hàng (" + bin.trim() + ")");
    }

    private void checkAccess(PaymentTransaction tx, AuthUser user) {
        if (user == null || user.id() == null || user.id() <= 0) {
            throw new AccessDeniedException("Yêu cầu đăng nhập để xem thông tin giao dịch.");
        }
        boolean isAdmin = user.roles() != null && user.roles().stream()
                .anyMatch(r -> "ADMIN".equals(r) || "ROLE_ADMIN".equals(r));
        if (!isAdmin && !user.id().equals(tx.getUserId())) {
            throw new AccessDeniedException("Bạn không có quyền xem thông tin giao dịch này.");
        }
    }
}
