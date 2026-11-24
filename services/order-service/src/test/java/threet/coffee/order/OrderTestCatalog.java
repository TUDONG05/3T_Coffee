package threet.coffee.order;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

final class OrderTestCatalog {
    private static final HttpServer SERVER;
    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            SERVER.createContext("/api/products/", exchange -> {
                byte[] body = "{\"id\":1,\"name\":\"Cà phê sữa đá\",\"price\":35000,\"available\":true,\"imageUrl\":\"https://example.com/coffee.jpg\",\"categoryName\":\"Cà phê\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json"); exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body); exchange.close();
            });
            SERVER.start();
        } catch (Exception ex) { throw new ExceptionInInitializerError(ex); }
    }
    static String url() { return "http://127.0.0.1:" + SERVER.getAddress().getPort(); }
}
