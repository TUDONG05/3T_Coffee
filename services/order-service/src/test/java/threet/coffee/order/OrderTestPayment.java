package threet.coffee.order;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

final class OrderTestPayment {
    static final String TEST_SECRET = "test-order-internal-secret";
    static final AtomicInteger INITIATE_COUNT = new AtomicInteger(0);
    static final AtomicInteger CANCEL_COUNT = new AtomicInteger(0);
    static final AtomicBoolean FAIL_NEXT_INITIATE = new AtomicBoolean(false);
    static volatile int initiateIndex = 0;

    private static final HttpServer SERVER;

    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            SERVER.createContext("/api/payments/internal/initiate", exchange -> {
                if (!TEST_SECRET.equals(exchange.getRequestHeaders().getFirst("X-Internal-Secret"))) {
                    sendJson(exchange, 403, "{}");
                    return;
                }
                if (FAIL_NEXT_INITIATE.getAndSet(false)) {
                    sendJson(exchange, 502, "{\"detail\":\"payOS down\"}");
                    return;
                }
                INITIATE_COUNT.incrementAndGet();
                int idx = ++initiateIndex;
                String exp = Instant.now().plusSeconds(900).toString();
                String body = String.format("""
                        {
                          "transactionCode": "TXNPAYOS%d",
                          "status": "PENDING",
                          "qrCode": "00020101021238570010A000000727012700069704220113VQR3T000%d",
                          "checkoutUrl": "https://pay.payos.vn/web/plink_%d",
                          "bankName": "MB Bank",
                          "accountNo": "VQR3T000%d",
                          "accountName": "3T COFFEE",
                          "transferContent": "3T TEST%d",
                          "expiredAt": "%s"
                        }
                        """, idx, idx, idx, idx, idx, exp);
                sendJson(exchange, 201, body);
            });

            SERVER.createContext("/api/payments/internal/order/", exchange -> {
                if (!TEST_SECRET.equals(exchange.getRequestHeaders().getFirst("X-Internal-Secret"))) {
                    sendJson(exchange, 403, "{}");
                    return;
                }
                String exp = Instant.now().plusSeconds(900).toString();
                String body = String.format("""
                        {
                          "transactionCode": "TXNPAYOS_EXISTING",
                          "status": "PENDING",
                          "qrCode": "00020101021238570010A000000727012700069704220113VQR3TEXISTING",
                          "checkoutUrl": "https://pay.payos.vn/web/plink_existing",
                          "bankName": "MB Bank",
                          "accountNo": "VQR3TEXISTING",
                          "accountName": "3T COFFEE",
                          "transferContent": "3T EXISTING",
                          "expiredAt": "%s"
                        }
                        """, exp);
                sendJson(exchange, 200, body);
            });

            SERVER.createContext("/api/payments/order/", exchange -> {
                String auth = exchange.getRequestHeaders().getFirst("Authorization");
                if (auth == null || !auth.startsWith("Bearer ")) {
                    sendJson(exchange, 401, "{}");
                    return;
                }
                String exp = Instant.now().plusSeconds(900).toString();
                String body = String.format("""
                        {
                          "transactionCode": "TXNPAYOS_EXISTING",
                          "status": "PENDING",
                          "qrCode": "00020101021238570010A000000727012700069704220113VQR3TEXISTING",
                          "checkoutUrl": "https://pay.payos.vn/web/plink_existing",
                          "bankName": "MB Bank",
                          "accountNo": "VQR3TEXISTING",
                          "accountName": "3T COFFEE",
                          "transferContent": "3T EXISTING",
                          "expiredAt": "%s"
                        }
                        """, exp);
                sendJson(exchange, 200, body);
            });

            SERVER.createContext("/api/payments/internal/cancel/", exchange -> {
                if (!TEST_SECRET.equals(exchange.getRequestHeaders().getFirst("X-Internal-Secret"))) {
                    sendJson(exchange, 403, "{}");
                    return;
                }
                CANCEL_COUNT.incrementAndGet();
                sendJson(exchange, 204, "");
            });
            SERVER.start();
        } catch (Exception ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    static String url() {
        return "http://127.0.0.1:" + SERVER.getAddress().getPort();
    }

    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }
}
