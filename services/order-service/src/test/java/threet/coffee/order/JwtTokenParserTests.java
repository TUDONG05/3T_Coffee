package threet.coffee.order;

import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import threet.coffee.order.config.JwtTokenParser;
import static org.assertj.core.api.Assertions.*;

class JwtTokenParserTests {
    @Test void signatureAndExpirationAreMandatory() throws Exception {
        var parser = new JwtTokenParser("http://unused", OrderTestTokens.publicKey());
        assertThat(parser.parse(OrderTestTokens.token(1, "test@local", "CUSTOMER")).getSubject()).isEqualTo("1");
        assertThat(parser.parse("eyJhbGciOiJub25lIn0.eyJzdWIiOiIxIn0.")).isNull();
        assertThat(parser.parse(Jwts.builder().subject("1").signWith(OrderTestTokens.KEYS.getPrivate()).compact())).isNull();
        assertThat(parser.parse(Jwts.builder().subject("1").expiration(Date.from(Instant.now().minusSeconds(1))).signWith(OrderTestTokens.KEYS.getPrivate()).compact())).isNull();
        assertThat(parser.parse(Jwts.builder().subject("0").expiration(Date.from(Instant.now().plusSeconds(60))).signWith(OrderTestTokens.KEYS.getPrivate()).compact())).isNull();
        var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048);
        assertThat(parser.parse(Jwts.builder().subject("1").expiration(Date.from(Instant.now().plusSeconds(60))).signWith(generator.generateKeyPair().getPrivate()).compact())).isNull();
    }

    @Test void identityKeyOutageIsServiceUnavailableInsteadOfInvalidSession() throws Exception {
        var identity = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        identity.createContext("/key", exchange -> { exchange.sendResponseHeaders(503, -1); exchange.close(); });
        identity.start();
        try {
            var parser = new JwtTokenParser("http://127.0.0.1:" + identity.getAddress().getPort() + "/key", "");
            assertThatThrownBy(() -> parser.parse(OrderTestTokens.token(1, "test@local", "CUSTOMER")))
                    .isInstanceOfSatisfying(ResponseStatusException.class, error -> assertThat(error.getStatusCode().value()).isEqualTo(503));
        } finally { identity.stop(0); }
    }

    @Test void signedTokensRecoverImmediatelyWhenIdentityRestartsWithANewKey() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048);
        KeyPair replacement = generator.generateKeyPair();
        var active = new AtomicReference<>(OrderTestTokens.KEYS);
        var identity = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        identity.createContext("/key", exchange -> {
            byte[] body = ("{\"publicKey\":\"" + Base64.getEncoder().encodeToString(active.get().getPublic().getEncoded()) + "\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json"); exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body); exchange.close();
        });
        identity.start();
        try {
            var parser = new JwtTokenParser("http://127.0.0.1:" + identity.getAddress().getPort() + "/key", "");
            assertThat(parser.parse(OrderTestTokens.token(1, "test@local", "CUSTOMER"))).isNotNull();
            active.set(replacement);
            String rotated = Jwts.builder().subject("2").expiration(Date.from(Instant.now().plusSeconds(60))).signWith(replacement.getPrivate()).compact();
            assertThat(parser.parse(rotated).getSubject()).isEqualTo("2");
        } finally { identity.stop(0); }
    }
}
