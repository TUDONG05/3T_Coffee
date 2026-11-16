package threet.coffee.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.repository.PendingPasswordResetRepository;
import threet.coffee.identity.repository.PendingRegistrationRepository;
import threet.coffee.identity.repository.RefreshTokenRepository;
import threet.coffee.identity.repository.UserRepository;
import threet.coffee.identity.support.TestMailConfiguration;
import threet.coffee.identity.support.TestMailConfiguration.CapturingMailPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(TestMailConfiguration.class)
class PasswordResetOtpTest {

    @LocalServerPort int port;
    @Autowired PendingPasswordResetRepository pendingResets;
    @Autowired PendingRegistrationRepository pendingRegistrations;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository refreshTokens;
    @Autowired CapturingMailPort mail;
    @Autowired PasswordEncoder encoder;

    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @AfterEach
    void cleanup() {
        refreshTokens.deleteAll();
        pendingResets.deleteAll();
        pendingRegistrations.deleteAll();
        users.deleteAll();
        mail.reset();
    }

    @Test
    void passwordResetOtpFullFlow() throws Exception {
        User user = new User();
        user.setEmail("resetuser@example.com");
        user.setPasswordHash(encoder.encode("OldPass123"));
        user.setFullName("Reset User");
        users.save(user);

        // 1. Request OTP
        Result init = post("/forgot-password/otp", Map.of("email", "resetuser@example.com"));
        assertThat(init.status()).isEqualTo(200);
        String resetId = init.body().get("resetId").asText();
        assertThat(resetId).isNotBlank();

        String code = mail.codeFor("resetuser@example.com");
        assertThat(code).matches("[0-9]{6}");

        // 2. Verify with wrong OTP
        Result wrongOtp = post("/forgot-password/verify-otp", Map.of("resetId", resetId, "otp", "000000"));
        assertThat(wrongOtp.status()).isEqualTo(400);

        // 3. Verify with correct OTP
        Result verify = post("/forgot-password/verify-otp", Map.of("resetId", resetId, "otp", code));
        assertThat(verify.status()).isEqualTo(200);
        String resetToken = verify.body().get("resetToken").asText();
        assertThat(resetToken).isNotBlank();

        // 4. Confirm new password
        Result reset = post("/forgot-password/reset", Map.of(
                "resetId", resetId,
                "resetToken", resetToken,
                "newPassword", "NewPass987"
        ));
        assertThat(reset.status()).isEqualTo(200);

        // 5. Login with new password
        Result loginNew = post("/login", Map.of("email", "resetuser@example.com", "password", "NewPass987"));
        assertThat(loginNew.status()).isEqualTo(200);

        // 6. Old password fails
        Result loginOld = post("/login", Map.of("email", "resetuser@example.com", "password", "OldPass123"));
        assertThat(loginOld.status()).isEqualTo(401);
    }

    @Test
    void nonExistingEmailReturnsError() throws Exception {
        Result init = post("/forgot-password/otp", Map.of("email", "nobody@example.com"));
        assertThat(init.status()).isEqualTo(404);
    }

    private Result post(String path, Map<String, Object> body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth" + path))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        return new Result(response.statusCode(), response.body().isBlank() ? null : json.readTree(response.body()));
    }

    record Result(int status, JsonNode body) {}
}
