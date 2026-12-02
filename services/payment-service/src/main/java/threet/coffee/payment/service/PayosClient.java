package threet.coffee.payment.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import threet.coffee.payment.config.PayosProperties;
import threet.coffee.payment.exception.PaymentExceptions.PaymentGatewayException;

@Component
public class PayosClient {

    private static final Logger log = LoggerFactory.getLogger(PayosClient.class);

    public record PayosPaymentLinkData(
            String bin,
            String accountNumber,
            String accountName,
            long amount,
            String description,
            long orderCode,
            String paymentLinkId,
            String status,
            String checkoutUrl,
            String qrCode
    ) {}

    public record PayosPaymentStatusData(
            String id,
            long orderCode,
            long amount,
            long amountPaid,
            long amountRemaining,
            String status
    ) {}

    private final PayosProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    public PayosClient(PayosProperties properties) {
        this.properties = properties;
    }

    public PayosPaymentLinkData createPaymentLink(
            long orderCode,
            long amount,
            String description,
            long expiredAtEpochSec) {
        ensureConfigured();
        String signature = PayosSignatureUtil.signPaymentRequest(
                amount,
                properties.getCancelUrl(),
                description,
                orderCode,
                properties.getReturnUrl(),
                properties.getChecksumKey());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("orderCode", orderCode);
        body.put("amount", amount);
        body.put("description", description);
        body.put("returnUrl", properties.getReturnUrl());
        body.put("cancelUrl", properties.getCancelUrl());
        body.put("expiredAt", expiredAtEpochSec);
        body.put("signature", signature);

        JsonNode root = postJson("/v2/payment-requests", body);
        JsonNode data = root.path("data");
        String qrCode = data.path("qrCode").asText("");
        if (qrCode.isBlank()) {
            throw new PaymentGatewayException("payOS không trả về mã VietQR hợp lệ.");
        }
        return new PayosPaymentLinkData(
                data.path("bin").asText(""),
                data.path("accountNumber").asText(""),
                data.path("accountName").asText(""),
                data.path("amount").asLong(amount),
                data.path("description").asText(description),
                data.path("orderCode").asLong(orderCode),
                data.path("paymentLinkId").asText(""),
                data.path("status").asText("PENDING"),
                data.path("checkoutUrl").asText(""),
                qrCode
        );
    }

    public PayosPaymentStatusData getPaymentLinkInfo(long orderCode) {
        ensureConfigured();
        JsonNode root = getJson("/v2/payment-requests/" + orderCode);
        JsonNode data = root.path("data");
        return new PayosPaymentStatusData(
                data.path("id").asText(""),
                data.path("orderCode").asLong(orderCode),
                data.path("amount").asLong(0),
                data.path("amountPaid").asLong(0),
                data.path("amountRemaining").asLong(0),
                data.path("status").asText("PENDING")
        );
    }

    public void cancelPaymentLink(long orderCode, String reason) {
        cancelPaymentLink(orderCode, reason, true);
    }

    public void cancelPaymentLink(long orderCode, String reason, boolean bestEffort) {
        ensureConfigured();
        Map<String, Object> body = Map.of("cancellationReason",
                reason != null && !reason.isBlank() ? reason : "Khách hàng hủy đơn");
        try {
            postJson("/v2/payment-requests/" + orderCode + "/cancel", body);
        } catch (PaymentGatewayException ex) {
            if (bestEffort) {
                log.warn("payOS cancel returned notice for orderCode={}: {}", orderCode, ex.getMessage());
                return;
            }
            throw ex;
        }
    }

    private JsonNode postJson(String path, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl() + path))
                    .timeout(Duration.ofSeconds(6))
                    .header("Content-Type", "application/json")
                    .header("x-client-id", properties.getClientId())
                    .header("x-api-key", properties.getApiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            return parsePayosResponse(path, response);
        } catch (PaymentGatewayException ex) {
            throw ex;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new PaymentGatewayException("Không thể kết nối tới cổng thanh toán payOS: " + ex.getMessage(), ex);
        }
    }

    private JsonNode getJson(String path) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl() + path))
                    .timeout(Duration.ofSeconds(6))
                    .header("x-client-id", properties.getClientId())
                    .header("x-api-key", properties.getApiKey())
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            return parsePayosResponse(path, response);
        } catch (PaymentGatewayException ex) {
            throw ex;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new PaymentGatewayException("Không thể truy vấn trạng thái payOS: " + ex.getMessage(), ex);
        }
    }

    private JsonNode parsePayosResponse(String path, HttpResponse<String> response) throws Exception {
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.warn("payOS HTTP {} on {}: {}", response.statusCode(), path, response.body());
            throw new PaymentGatewayException("Cổng thanh toán payOS trả về mã lỗi HTTP " + response.statusCode());
        }
        JsonNode root = objectMapper.readTree(response.body());
        String code = root.path("code").asText("");
        if (!"00".equals(code)) {
            String desc = root.path("desc").asText("Lỗi không xác định từ payOS");
            log.warn("payOS business error on {}: code={}, desc={}", path, code, desc);
            throw new PaymentGatewayException("payOS từ chối yêu cầu (" + code + "): " + desc);
        }
        return root;
    }

    private String baseUrl() {
        String base = properties.getBaseUrl();
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    private void ensureConfigured() {
        if (!properties.isConfigured()) {
            throw new PaymentGatewayException("Cổng thanh toán payOS chưa được cấu hình (thiếu PAYOS_CLIENT_ID / PAYOS_API_KEY / PAYOS_CHECKSUM_KEY).");
        }
    }
}
