package threet.coffee.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.entity.UserStatus;
import threet.coffee.identity.repository.GoogleLoginChallengeRepository;
import threet.coffee.identity.repository.PasswordResetTokenRepository;
import threet.coffee.identity.repository.RefreshTokenRepository;
import threet.coffee.identity.repository.UserRepository;
import threet.coffee.identity.service.GoogleTokenVerifier;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "identity.google.client-id=test-client.apps.googleusercontent.com")
@ActiveProfiles("test")
@Import(GoogleAuthFlowTest.LocalGoogleKeys.class)
class GoogleAuthFlowTest {
    @TestConfiguration
    static class LocalGoogleKeys {
        @Bean @Primary
        GoogleTokenVerifier localVerifier() { return GoogleTestTokens.verifier(); }
    }

    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired GoogleLoginChallengeRepository challenges;
    @Autowired RefreshTokenRepository refreshTokens;
    @Autowired PasswordResetTokenRepository resets;
    @Autowired PasswordEncoder encoder;
    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @AfterEach
    void cleanup() {
        refreshTokens.deleteAll(); resets.deleteAll(); challenges.deleteAll(); users.deleteAll();
    }

    @Test
    void createsCustomerAndReturnsExistingJwtSession() throws Exception {
        Challenge challenge = challenge();
        HttpResponse<String> response = googleLogin(GoogleTestTokens.token("subject-1", "new-google@example.com",
                challenge.nonce()), challenge.cookie());
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.get("accessToken").asText()).isNotBlank();
        assertThat(body.get("refreshToken").asText()).isNotBlank();
        assertThat(body.get("user").get("roles").get(0).asText()).isEqualTo("CUSTOMER");
        assertThat(body.get("user").get("passwordLoginEnabled").asBoolean()).isFalse();
        assertThat(body.get("user").get("deliveryAddress").isNull()).isTrue();
        assertThat(users.findByGoogleSub("subject-1")).isPresent();
        assertThat(response.headers().firstValue("Set-Cookie").orElseThrow()).contains("Max-Age=0");
        HttpResponse<String> me = http.send(HttpRequest.newBuilder(url("/api/users/me"))
                .header("Authorization", "Bearer " + body.get("accessToken").asText()).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(me.statusCode()).isEqualTo(200);
    }

    @Test
    void stableSubjectKeepsProfileAndDoesNotCreateDuplicateWhenGoogleEmailChanges() throws Exception {
        Challenge first = challenge();
        assertThat(googleLogin(GoogleTestTokens.token("subject-2", "first@example.com", first.nonce()),
                first.cookie()).statusCode()).isEqualTo(200);
        User user = users.findByGoogleSub("subject-2").orElseThrow();
        Long id = user.getId();
        user.setFullName("Edited Name"); user.setPhone("0901234567"); user.setDeliveryAddress("Saved address");
        users.save(user);
        Challenge second = challenge();
        HttpResponse<String> response = googleLogin(
                GoogleTestTokens.token("subject-2", "changed@example.com", second.nonce()), second.cookie());
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode info = json.readTree(response.body()).get("user");
        assertThat(info.get("id").asLong()).isEqualTo(id);
        assertThat(info.get("email").asText()).isEqualTo("changed@example.com");
        assertThat(info.get("fullName").asText()).isEqualTo("Edited Name");
        assertThat(info.get("deliveryAddress").asText()).isEqualTo("Saved address");
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void googleOnlyAccountCannotBeRecoveredThroughAStaleEmailAddress() throws Exception {
        User user = localUser("google-recovery@example.com");
        user.setGoogleSub("recovery-subject"); users.save(user);
        HttpResponse<String> forgot = http.send(HttpRequest.newBuilder(url("/api/auth/forgot-password"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"google-recovery@example.com\"}"))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(forgot.statusCode()).isEqualTo(200);
        assertThat(resets.count()).isZero();
        var legacyReset = new threet.coffee.identity.entity.PasswordResetToken();
        legacyReset.setUser(user);
        legacyReset.setTokenHash(java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest("old-reset".getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        legacyReset.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5));
        resets.save(legacyReset);
        HttpResponse<String> reset = http.send(HttpRequest.newBuilder(url("/api/auth/reset-password"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"token\":\"old-reset\",\"newPassword\":\"NewPassw0rd\"}"))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(reset.statusCode()).isEqualTo(401);
        assertThat(users.findById(user.getId()).orElseThrow().getPasswordHash()).isEqualTo(user.getPasswordHash());
    }

    @Test
    void simultaneousFirstSignInsCreateOneCustomerWithoutServerErrors() throws Exception {
        Challenge first = challenge();
        Challenge second = challenge();
        String firstToken = GoogleTestTokens.token("concurrent-subject", "concurrent@example.com", first.nonce());
        String secondToken = GoogleTestTokens.token("concurrent-subject", "concurrent@example.com", second.nonce());
        var firstRequest = http.sendAsync(googleRequest(firstToken, first.cookie()), HttpResponse.BodyHandlers.ofString());
        var secondRequest = http.sendAsync(googleRequest(secondToken, second.cookie()), HttpResponse.BodyHandlers.ofString());
        var firstResponse = firstRequest.get();
        var secondResponse = secondRequest.get();
        assertThat(firstResponse.statusCode()).isEqualTo(200);
        assertThat(secondResponse.statusCode()).isEqualTo(200);
        assertThat(json.readTree(firstResponse.body()).get("user").get("id").asLong())
                .isEqualTo(json.readTree(secondResponse.body()).get("user").get("id").asLong());
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void refusesImplicitLinkToExistingPasswordAccount() throws Exception {
        User user = localUser("existing@example.com");
        String hash = user.getPasswordHash();
        Challenge challenge = challenge();
        HttpResponse<String> response = googleLogin(
                GoogleTestTokens.token("new-subject", user.getEmail(), challenge.nonce()), challenge.cookie());
        assertThat(response.statusCode()).isEqualTo(409);
        User unchanged = users.findById(user.getId()).orElseThrow();
        assertThat(unchanged.getGoogleSub()).isNull();
        assertThat(unchanged.getPasswordHash()).isEqualTo(hash);
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void lockedGoogleAccountCannotSignIn() throws Exception {
        User user = localUser("locked-google@example.com");
        user.setGoogleSub("locked-subject"); user.setStatus(UserStatus.LOCKED); users.save(user);
        Challenge challenge = challenge();
        assertThat(googleLogin(GoogleTestTokens.token("locked-subject", user.getEmail(), challenge.nonce()),
                challenge.cookie()).statusCode()).isEqualTo(403);
        assertThat(refreshTokens.count()).isZero();
    }

    @Test
    void rejectsMissingWrongExpiredAndReplayedNonce() throws Exception {
        Challenge challenge = challenge();
        String token = GoogleTestTokens.token("nonce-user", "nonce@example.com", challenge.nonce());
        assertThat(googleLogin(token, null).statusCode()).isEqualTo(401);
        assertThat(googleLogin(GoogleTestTokens.token("nonce-user", "nonce@example.com", "wrong-nonce"),
                challenge.cookie()).statusCode()).isEqualTo(401);
        assertThat(googleLogin(token, challenge.cookie()).statusCode()).isEqualTo(200);
        assertThat(googleLogin(token, challenge.cookie()).statusCode()).isEqualTo(401);
        Challenge expired = challenge();
        var stored = challenges.findAll().stream().filter(value -> value.getUsedAt() == null).findFirst().orElseThrow();
        stored.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1)); challenges.save(stored);
        assertThat(googleLogin(GoogleTestTokens.token("expired-user", "expired@example.com", expired.nonce()),
                expired.cookie()).statusCode()).isEqualTo(401);
        assertThat(users.count()).isEqualTo(1);
    }

    private User localUser(String email) {
        User user = new User(); user.setEmail(email); user.setFullName("Local User");
        user.setPasswordHash(encoder.encode("Passw0rd1")); return users.save(user);
    }

    private Challenge challenge() throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(url("/api/auth/google/challenge"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        String cookie = response.headers().firstValue("Set-Cookie").orElseThrow();
        assertThat(cookie).contains("HttpOnly", "SameSite=Strict", "Path=/api/auth/google");
        return new Challenge(json.readTree(response.body()).get("nonce").asText(), cookie.split(";", 2)[0]);
    }

    private HttpResponse<String> googleLogin(String credential, String cookie) throws Exception {
        return http.send(googleRequest(credential, cookie), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest googleRequest(String credential, String cookie) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(url("/api/auth/google"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(java.util.Map.of("credential", credential))));
        if (cookie != null) request.header("Cookie", cookie);
        return request.build();
    }

    private URI url(String path) { return URI.create("http://localhost:" + port + path); }
    private record Challenge(String nonce, String cookie) {}
}
