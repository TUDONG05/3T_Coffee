package threet.coffee.payment.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.payment.config.AuthUser;
import threet.coffee.payment.dto.PaymentDtos;
import threet.coffee.payment.dto.PaymentDtos.InitiatePaymentRequest;
import threet.coffee.payment.dto.PaymentDtos.PaymentConfirmResponse;
import threet.coffee.payment.dto.PaymentDtos.PaymentTransactionResponse;
import threet.coffee.payment.dto.PaymentDtos.PaymentWebhookNotification;
import threet.coffee.payment.entity.PaymentTransaction;
import threet.coffee.payment.exception.PaymentExceptions.PaymentBadRequestException;
import threet.coffee.payment.exception.PaymentExceptions.PaymentNotFoundException;
import threet.coffee.payment.repository.PaymentTransactionRepository;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentTransactionRepository transactionRepository;
    private final String orderUrl;
    private final String bankId;
    private final String accountNo;
    private final String accountName;
    private final String template;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PaymentService(
            PaymentTransactionRepository transactionRepository,
            @Value("${app.services.order-url:http://localhost:8084}") String orderUrl,
            @Value("${app.vietqr.bank-id:MB}") String bankId,
            @Value("${app.vietqr.account-no:0388888888}") String accountNo,
            @Value("${app.vietqr.account-name:CONG TY 3T COFFEE}") String accountName,
            @Value("${app.vietqr.template:compact}") String template) {
        this.transactionRepository = transactionRepository;
        this.orderUrl = orderUrl;
        this.bankId = bankId;
        this.accountNo = accountNo;
        this.accountName = accountName;
        this.template = template;
    }

    @Transactional
    public PaymentTransactionResponse initiatePayment(InitiatePaymentRequest req) {
        if (req.amount() <= 0) {
            throw new PaymentBadRequestException("Số tiền thanh toán phải lớn hơn 0");
        }

        // Check if an existing pending transaction exists for this order
        Optional<PaymentTransaction> existingOpt = transactionRepository.findTopByOrderIdOrderByCreatedAtDesc(req.orderId());
        if (existingOpt.isPresent()) {
            PaymentTransaction existing = existingOpt.get();
            if ("PENDING".equals(existing.getStatus()) && existing.getAmount().equals(req.amount())) {
                return PaymentTransactionResponse.fromEntity(existing);
            }
        }

        String transactionCode = "TXN" + System.currentTimeMillis() + (int) (Math.random() * 900 + 100);
        String transferContent = "3T " + req.orderCode().replace("-", "");

        String vietqrUrl = null;
        if ("VIETQR".equalsIgnoreCase(req.paymentMethod())) {
            String encodedAccountName = URLEncoder.encode(accountName, StandardCharsets.UTF_8);
            String encodedMemo = URLEncoder.encode(transferContent, StandardCharsets.UTF_8);
            vietqrUrl = String.format("https://img.vietqr.io/image/%s-%s-%s.png?amount=%d&addInfo=%s&accountName=%s",
                    bankId, accountNo, template, req.amount(), encodedMemo, encodedAccountName);
        }

        PaymentTransaction tx = new PaymentTransaction();
        tx.setTransactionCode(transactionCode);
        tx.setOrderId(req.orderId());
        tx.setOrderCode(req.orderCode());
        tx.setUserId(req.userId());
        tx.setAmount(req.amount());
        tx.setPaymentMethod(req.paymentMethod().toUpperCase());
        tx.setStatus("PENDING");
        tx.setVietqrUrl(vietqrUrl);
        tx.setBankName(bankId);
        tx.setAccountNo(accountNo);
        tx.setAccountName(accountName);
        tx.setTransferContent(transferContent);
        tx.setCreatedAt(Instant.now());
        tx.setUpdatedAt(Instant.now());

        PaymentTransaction saved = transactionRepository.save(tx);
        log.info("Payment initiated: txCode={}, orderCode={}, method={}, amount={}",
                transactionCode, req.orderCode(), req.paymentMethod(), req.amount());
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
        PaymentTransaction tx = transactionRepository.findTopByOrderIdOrderByCreatedAtDesc(orderId)
                .orElseThrow(() -> new PaymentNotFoundException("Không tìm thấy giao dịch cho đơn hàng #" + orderId));

        checkAccess(tx, user);
        return PaymentTransactionResponse.fromEntity(tx);
    }

    @Transactional
    public PaymentConfirmResponse confirmPayment(String transactionCode, AuthUser user) {
        PaymentTransaction tx = transactionRepository.findByTransactionCode(transactionCode)
                .orElseThrow(() -> new PaymentNotFoundException("Không tìm thấy giao dịch: " + transactionCode));

        checkAccess(tx, user);

        if ("SUCCESS".equalsIgnoreCase(tx.getStatus())) {
            return new PaymentConfirmResponse(true, "Giao dịch đã được thanh toán thành công trước đó.", PaymentTransactionResponse.fromEntity(tx));
        }

        tx.setStatus("SUCCESS");
        tx.setPaidAt(Instant.now());
        PaymentTransaction saved = transactionRepository.save(tx);
        log.info("Payment confirmed: txCode={}, orderId={}", transactionCode, tx.getOrderId());

        // Notify order service
        notifyOrderService(saved);

        return new PaymentConfirmResponse(true, "Thanh toán thành công!", PaymentTransactionResponse.fromEntity(saved));
    }

    private void checkAccess(PaymentTransaction tx, AuthUser user) {
        if (user == null) {
            return; // Allow internal system calls or public token calls if verified by filter
        }
        boolean isAdmin = user.roles() != null && user.roles().stream().anyMatch(r -> r.contains("ADMIN"));
        if (!isAdmin && user.id() != null && !user.id().equals(tx.getUserId())) {
            throw new AccessDeniedException("Bạn không có quyền xem thông tin giao dịch này.");
        }
    }

    private void notifyOrderService(PaymentTransaction tx) {
        try {
            PaymentWebhookNotification payload = new PaymentWebhookNotification(
                    tx.getOrderId(),
                    tx.getOrderCode(),
                    "PAID",
                    tx.getTransactionCode()
            );

            URI uri = URI.create(orderUrl + "/api/orders/webhook/payment-status");
            HttpURLConnection conn = (HttpURLConnection) uri.toURL().openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(5000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");

            byte[] jsonBytes = objectMapper.writeValueAsBytes(payload);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBytes);
            }

            int code = conn.getResponseCode();
            log.info("Notified order service about payment: orderId={}, responseCode={}", tx.getOrderId(), code);
        } catch (Exception ex) {
            log.error("Failed to notify order service about payment for orderId={}: {}", tx.getOrderId(), ex.getMessage());
        }
    }
}
