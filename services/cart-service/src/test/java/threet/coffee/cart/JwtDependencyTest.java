package threet.coffee.cart;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import threet.coffee.cart.config.CartJwtFilter;
import static org.assertj.core.api.Assertions.assertThat;

class JwtDependencyTest {
    @Test void unavailablePublicKeyDoesNotReportAnInvalidUserSession() throws Exception {
        var identity = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        identity.createContext("/api/auth/public-key", exchange -> {
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
        });
        identity.start();
        try {
            var filter = new CartJwtFilter("http://127.0.0.1:" + identity.getAddress().getPort(), "");
            var request = new MockHttpServletRequest("GET", "/api/cart");
            request.addHeader("Authorization", "Bearer existing-session");
            var response = new MockHttpServletResponse();
            var reachedBusinessApi = new AtomicBoolean();
            filter.doFilter(request, response, (req, res) -> reachedBusinessApi.set(true));
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(reachedBusinessApi).isFalse();
        } finally { identity.stop(0); }
    }
}
