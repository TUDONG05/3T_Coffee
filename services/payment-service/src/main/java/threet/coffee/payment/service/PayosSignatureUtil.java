package threet.coffee.payment.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class PayosSignatureUtil {

    private static final ObjectMapper CANONICAL_MAPPER = new ObjectMapper()
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);

    private PayosSignatureUtil() {}

    public static String signPaymentRequest(
            long amount,
            String cancelUrl,
            String description,
            long orderCode,
            String returnUrl,
            String checksumKey) {
        String raw = "amount=" + amount
                + "&cancelUrl=" + safe(cancelUrl)
                + "&description=" + safe(description)
                + "&orderCode=" + orderCode
                + "&returnUrl=" + safe(returnUrl);
        return hmacSha256Hex(raw, checksumKey);
    }

    public static boolean verifyWebhookSignature(
            Map<String, Object> data,
            String receivedSignature,
            String checksumKey) {
        if (data == null || receivedSignature == null || receivedSignature.isBlank()
                || checksumKey == null || checksumKey.isBlank()) {
            return false;
        }
        String canonicalData = buildSortedQueryString(data);
        String expectedSignature = hmacSha256Hex(canonicalData, checksumKey);
        return MessageDigest.isEqual(
                expectedSignature.getBytes(StandardCharsets.UTF_8),
                receivedSignature.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }

    public static String buildSortedQueryString(Map<String, Object> data) {
        TreeMap<String, Object> sorted = new TreeMap<>(data);
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, Object> entry : sorted.entrySet()) {
            if (!first) {
                sb.append('&');
            }
            first = false;
            sb.append(entry.getKey()).append('=').append(serializeValue(entry.getValue()));
        }
        return sb.toString();
    }

    private static String serializeValue(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof List<?> || value instanceof Map<?, ?>) {
            try {
                return CANONICAL_MAPPER.writeValueAsString(value);
            } catch (Exception ex) {
                throw new IllegalStateException("Cannot serialize nested webhook field", ex);
            }
        }
        return String.valueOf(value);
    }

    public static String hmacSha256Hex(String data, String key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 signature", ex);
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
