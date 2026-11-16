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
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import threet.coffee.identity.entity.PendingRegistration;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.repository.PendingRegistrationRepository;
import threet.coffee.identity.repository.UserRepository;
import threet.coffee.identity.repository.RefreshTokenRepository;
import threet.coffee.identity.repository.PasswordResetTokenRepository;
import threet.coffee.identity.support.TestMailConfiguration;
import threet.coffee.identity.support.TestMailConfiguration.CapturingMailPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(TestMailConfiguration.class)
class RegistrationOtpTest {
    @LocalServerPort int port;
    @Autowired PendingRegistrationRepository pending;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository refreshTokens;
    @Autowired PasswordResetTokenRepository resets;
    @Autowired CapturingMailPort mail;
    @Autowired PasswordEncoder encoder;
    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @AfterEach
    void cleanup() {
        refreshTokens.deleteAll(); resets.deleteAll(); pending.deleteAll(); users.deleteAll(); mail.reset();
    }

    @Test
    void registrationNeedsEmailOtpBeforeCreatingUserOrSession() throws Exception {
        Result started = start("  Person@Example.com  ", "First1234", "First Person");
        // A syntactically invalid padded address is not normalized before @Email validation.
        assertThat(started.status()).isEqualTo(400);
        started = start("Person@Example.com", "First1234", "First Person");
        assertThat(started.status()).isEqualTo(202);
        String id = id(started);
        String code = mail.codeFor("person@example.com");
        assertThat(code).matches("[0-9]{6}");
        assertThat(started.body().get("email").asText()).isEqualTo("person@example.com");
        assertThat(started.body().get("expiresIn").asLong()).isBetween(290L, 300L);
        assertThat(started.body().get("retryAfter").asLong()).isBetween(50L, 60L);
        assertThat(started.raw()).doesNotContain("accessToken", "refreshToken", "otp", "password");
        assertThat(users.count()).isZero();
        assertThat(refreshTokens.count()).isZero();
        assertThat(post("/login", Map.of("email", "person@example.com", "password", "First1234")).status()).isEqualTo(401);
        PendingRegistration row = pending.findByRegistrationId(id).orElseThrow();
        assertThat(row.getOtpHash()).isNotEqualTo(code);
        assertThat(encoder.matches(code, row.getOtpHash())).isTrue();
        assertThat(encoder.matches("First1234", row.getPasswordHash())).isTrue();
        Result verified = verify(id, code);
        assertThat(verified.status()).isEqualTo(201);
        assertThat(verified.body().get("accessToken").asText()).isNotBlank();
        assertThat(users.count()).isEqualTo(1);
        assertThat(verify(id, code).status()).isEqualTo(400);
        assertThat(post("/register/resend", Map.of("registrationId", id)).status()).isEqualTo(400);
        row = pending.findByRegistrationId(id).orElseThrow();
        assertThat(row.getOtpHash()).isEqualTo("consumed");
        assertThat(row.getPasswordHash()).isEqualTo("consumed");
    }

    @Test
    void wrongOtpAttemptsCommitAndCannotBeResetByResendOrStart() throws Exception {
        Result started = start("attempts@example.com", "First1234", "Attempt User");
        String id = id(started);
        String rightCode = mail.codeFor("attempts@example.com");
        String wrongCode = rightCode.equals("000000") ? "111111" : "000000";
        for (int i = 1; i <= 5; i++) {
            assertThat(verify(id, wrongCode).status()).isEqualTo(i == 5 ? 429 : 400);
            assertThat(pending.findByRegistrationId(id).orElseThrow().getFailedAttempts()).isEqualTo(i);
        }
        assertThat(verify(id, rightCode).status()).isEqualTo(429);
        assertThat(post("/register/resend", Map.of("registrationId", id)).status()).isEqualTo(429);
        expire(id);
        assertThat(start("attempts@example.com", "Other1234", "Other User").status()).isEqualTo(429);
        assertThat(users.count()).isZero();
    }

    @Test
    void resendHasCooldownInvalidatesOldCodeAndKeepsAttemptCount() throws Exception {
        String id = id(start("resend@example.com", "First1234", "Resend User"));
        String oldCode = mail.codeFor("resend@example.com");
        Result throttled = post("/register/resend", Map.of("registrationId", id));
        assertThat(throttled.status()).isEqualTo(429);
        assertThat(throttled.body().get("retryAfterSeconds").asLong()).isPositive();
        allowResend(id);
        Result resent = post("/register/resend", Map.of("registrationId", id));
        assertThat(resent.status()).isEqualTo(200);
        String currentCode = mail.codeFor("resend@example.com");
        assertThat(currentCode).isNotEqualTo(oldCode);
        assertThat(verify(id, oldCode).status()).isEqualTo(400);
        allowResend(id);
        assertThat(post("/register/resend", Map.of("registrationId", id)).status()).isEqualTo(200);
        assertThat(pending.findByRegistrationId(id).orElseThrow().getFailedAttempts()).isEqualTo(1);
        assertThat(verify(id, mail.codeFor("resend@example.com")).status()).isEqualTo(201);
    }

    @Test
    void expiresAndCanBeResentWithoutSavingUser() throws Exception {
        String id = id(start("expiry@example.com", "First1234", "Expiry User"));
        expire(id);
        assertThat(verify(id, mail.codeFor("expiry@example.com")).status()).isEqualTo(400);
        assertThat(users.count()).isZero();
        allowResend(id);
        assertThat(post("/register/resend", Map.of("registrationId", id)).status()).isEqualTo(200);
        assertThat(verify(id, mail.codeFor("expiry@example.com")).status()).isEqualTo(201);
    }

    @Test
    void repeatedInitialRegistrationCannotReplacePendingCredentialsOrLeakId() throws Exception {
        String id = id(start("waiting@example.com", "First1234", "Original Person"));
        Result competing = start("WAITING@example.com", "Other1234", "Other Person");
        assertThat(competing.status()).isEqualTo(409);
        assertThat(competing.raw()).doesNotContain(id);
        assertThat(verify(id, mail.codeFor("waiting@example.com")).status()).isEqualTo(201);
        User saved = users.findByEmailIgnoreCase("waiting@example.com").orElseThrow();
        assertThat(saved.getFullName()).isEqualTo("Original Person");
        assertThat(encoder.matches("First1234", saved.getPasswordHash())).isTrue();
    }

    @Test
    void hourlySendingLimitSurvivesExpiredRegistrationRestart() throws Exception {
        String id = id(start("limit@example.com", "First1234", "Limit User"));
        for (int i = 0; i < 4; i++) {
            allowResend(id);
            assertThat(post("/register/resend", Map.of("registrationId", id)).status()).isEqualTo(200);
        }
        allowResend(id);
        assertThat(post("/register/resend", Map.of("registrationId", id)).status()).isEqualTo(429);
        expire(id);
        assertThat(start("limit@example.com", "Other1234", "Other Person").status()).isEqualTo(429);
    }

    @Test
    void smtpFailureRollsBackNewRegistrationAndFailedResend() throws Exception {
        mail.setFailing(true);
        Result failed = start("mail@example.com", "First1234", "Mail User");
        assertThat(failed.status()).isEqualTo(503);
        assertThat(failed.raw()).contains("Registration verification failed");
        assertThat(pending.count()).isZero();
        assertThat(users.count()).isZero();
        mail.setFailing(false);
        String id = id(start("mail@example.com", "First1234", "Mail User"));
        String oldCode = mail.codeFor("mail@example.com");
        allowResend(id);
        mail.setFailing(true);
        assertThat(post("/register/resend", Map.of("registrationId", id)).status()).isEqualTo(503);
        assertThat(pending.findByRegistrationId(id).orElseThrow().getSendCount()).isEqualTo(1);
        assertThat(verify(id, oldCode).status()).isEqualTo(201);
    }

    @Test
    void concurrentVerificationConsumesCodeOnlyOnce() throws Exception {
        String id = id(start("race@example.com", "First1234", "Race User"));
        String payload = json.writeValueAsString(Map.of("registrationId", id, "otp", mail.codeFor("race@example.com")));
        HttpRequest request = request("/register/verify", payload);
        var first = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        var second = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        assertThat(java.util.List.of(first.get().statusCode(), second.get().statusCode())).containsExactlyInAnyOrder(201, 400);
        assertThat(users.count()).isEqualTo(1);
        assertThat(refreshTokens.count()).isEqualTo(1);
    }

    @Test
    void emailClaimedInAnotherFlowCannotBeOverwrittenOrLinked() throws Exception {
        String id = id(start("claimed@example.com", "First1234", "Pending Person"));
        User existing = new User();
        existing.setEmail("claimed@example.com"); existing.setFullName("Google Person");
        existing.setGoogleSub("google-user"); existing.setPasswordHash("not-a-password");
        users.saveAndFlush(existing);
        assertThat(verify(id, mail.codeFor("claimed@example.com")).status()).isEqualTo(409);
        assertThat(users.count()).isEqualTo(1);
        assertThat(users.findByEmailIgnoreCase("claimed@example.com").orElseThrow().getFullName()).isEqualTo("Google Person");
        assertThat(refreshTokens.count()).isZero();
    }

    @Test
    void restartedExpiredRegistrationRotatesIdAndKeepsHourlyAttemptBudget() throws Exception {
        String firstId = id(start("restart@example.com", "First1234", "First Person"));
        String firstCode = mail.codeFor("restart@example.com");
        String wrong = firstCode.equals("000000") ? "111111" : "000000";
        assertThat(verify(firstId, wrong).status()).isEqualTo(400);
        expire(firstId);
        String secondId = id(start("restart@example.com", "Other1234", "Other Person"));
        assertThat(secondId).isNotEqualTo(firstId);
        assertThat(verify(firstId, firstCode).status()).isEqualTo(400);
        PendingRegistration row = pending.findByRegistrationId(secondId).orElseThrow();
        assertThat(row.getFailedAttempts()).isEqualTo(1);
        assertThat(row.getSendCount()).isEqualTo(2);
        assertThat(verify(secondId, mail.codeFor("restart@example.com")).status()).isEqualTo(201);
    }

    @Test
    void simultaneousInitialRequestsDoNotReplaceEachOthersCredentials() throws Exception {
        HttpRequest firstRequest = request("/register", json.writeValueAsString(Map.of(
                "email", "start-race@example.com", "password", "First1234", "fullName", "First Person")));
        HttpRequest secondRequest = request("/register", json.writeValueAsString(Map.of(
                "email", "start-race@example.com", "password", "Other1234", "fullName", "Other Person")));
        var first = client.sendAsync(firstRequest, HttpResponse.BodyHandlers.ofString());
        var second = client.sendAsync(secondRequest, HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> firstResponse = first.get();
        HttpResponse<String> secondResponse = second.get();
        assertThat(java.util.List.of(firstResponse.statusCode(), secondResponse.statusCode())).containsExactlyInAnyOrder(202, 409);
        JsonNode started = json.readTree(firstResponse.statusCode() == 202 ? firstResponse.body() : secondResponse.body());
        String id = started.get("registrationId").asText();
        assertThat(verify(id, mail.codeFor("start-race@example.com")).status()).isEqualTo(201);
        User user = users.findByEmailIgnoreCase("start-race@example.com").orElseThrow();
        assertThat(user.getFullName()).isEqualTo(firstResponse.statusCode() == 202 ? "First Person" : "Other Person");
    }

    private void expire(String id) {
        PendingRegistration row = pending.findByRegistrationId(id).orElseThrow();
        row.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1)); pending.saveAndFlush(row);
    }
    private void allowResend(String id) {
        PendingRegistration row = pending.findByRegistrationId(id).orElseThrow();
        row.setLastSentAt(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(61)); pending.saveAndFlush(row);
    }
    private String id(Result result) { assertThat(result.status()).isEqualTo(202); return result.body().get("registrationId").asText(); }
    private Result start(String email, String password, String name) throws Exception { return post("/register", Map.of("email", email, "password", password, "fullName", name)); }
    private Result verify(String id, String otp) throws Exception { return post("/register/verify", Map.of("registrationId", id, "otp", otp)); }
    private HttpRequest request(String path, String body) { return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth" + path)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(); }
    private Result post(String path, Object body) throws Exception {
        HttpResponse<String> response = client.send(request(path, json.writeValueAsString(body)), HttpResponse.BodyHandlers.ofString());
        return new Result(response.statusCode(), json.readTree(response.body().isBlank() ? "{}" : response.body()), response.body());
    }
    private record Result(int status, JsonNode body, String raw) {}
}
