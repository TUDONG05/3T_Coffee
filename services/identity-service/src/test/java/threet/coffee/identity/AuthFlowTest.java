package threet.coffee.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.context.annotation.Import;
import threet.coffee.identity.support.TestMailConfiguration;
import threet.coffee.identity.support.TestMailConfiguration.CapturingMailPort;
import threet.coffee.identity.repository.PendingRegistrationRepository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import threet.coffee.identity.service.LoggingMailService;
import threet.coffee.identity.repository.PasswordResetTokenRepository;
import threet.coffee.identity.repository.RefreshTokenRepository;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.repository.UserRepository;
import threet.coffee.identity.entity.UserRole;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(TestMailConfiguration.class)
class AuthFlowTest {

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;
    @Autowired
    RefreshTokenRepository refreshTokens;
    @Autowired
    PasswordResetTokenRepository resetTokens;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    LoggingMailService mail;

    @Autowired CapturingMailPort registrationMail;
    @Autowired PendingRegistrationRepository pendingRegistrations;

    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper om = new ObjectMapper();

    @AfterEach
    void cleanUp() {
        refreshTokens.deleteAll();
        resetTokens.deleteAll();
        pendingRegistrations.deleteAll();
        registrationMail.reset();
        users.deleteAll();
    }

    @Test
    void registerLoginRefreshLogoutHappyPath() throws Exception {
        ApiResult register = registerVerified( json(
                "ann@example.com", "Passw0rd1", "Ann Tran", "0901234567"), null);
        assertThat(register.status()).isEqualTo(201);
        assertThat(register.body().get("accessToken").asText()).isNotBlank();
        assertThat(register.body().get("refreshToken").asText()).isNotBlank();
        assertThat(register.body().get("user").get("email").asText()).isEqualTo("ann@example.com");

        ApiResult me = get("/api/users/me", register.body().get("accessToken").asText());
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.body().get("email").asText()).isEqualTo("ann@example.com");

        ApiResult refresh = post("/api/auth/refresh",
                "{\"refreshToken\":\"" + register.body().get("refreshToken").asText() + "\"}", null);
        assertThat(refresh.status()).isEqualTo(200);
        assertThat(refresh.body().get("accessToken").asText())
                .isNotEqualTo(register.body().get("accessToken").asText());

        ApiResult replay = post("/api/auth/refresh",
                "{\"refreshToken\":\"" + register.body().get("refreshToken").asText() + "\"}", null);
        assertThat(replay.status()).isEqualTo(401);

        ApiResult logout = post("/api/auth/logout",
                "{\"refreshToken\":\"" + refresh.body().get("refreshToken").asText() + "\"}", null);
        assertThat(logout.status()).isEqualTo(204);

        ApiResult afterLogout = post("/api/auth/refresh",
                "{\"refreshToken\":\"" + refresh.body().get("refreshToken").asText() + "\"}", null);
        assertThat(afterLogout.status()).isEqualTo(401);
    }

    @Test
    void duplicateEmailIsRejected() throws Exception {
        assertThat(registerVerified( json("dup@example.com", "Passw0rd1", "Dup One", null), null)
                .status()).isEqualTo(201);
        assertThat(registerVerified( json("dup@example.com", "Passw0rd2", "Dup Two", null), null)
                .status()).isEqualTo(409);
    }

    @Test
    void weakPasswordIsRejected() throws Exception {
        assertThat(registerVerified( json("weak@example.com", "short", "Weak User", null), null)
                .status()).isEqualTo(400);
    }

    @Test
    void loginWithWrongPasswordIsUnauthorized() throws Exception {
        registerVerified( json("bob@example.com", "Passw0rd1", "Bob Ngo", null), null);
        assertThat(post("/api/auth/login", "{\"email\":\"bob@example.com\",\"password\":\"WrongPass1\"}", null)
                .status()).isEqualTo(401);
    }

    @Test
    void meWithoutTokenIsUnauthorized() throws Exception {
        assertThat(get("/api/users/me", null).status()).isEqualTo(401);
    }

    @Test
    void selfProfileUpdateAndPasswordChange() throws Exception {
        ApiResult register = registerVerified( json("carl@example.com", "Passw0rd1", "Carl Le", null), null);
        String token = register.body().get("accessToken").asText();

        ApiResult updated = put("/api/users/me",
                "{\"fullName\":\"CarlUpdated\",\"phone\":\"0987654321\"}", token);
        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.body().get("fullName").asText()).isEqualTo("CarlUpdated");

        ApiResult wrongCurrent = put("/api/users/me/password",
                "{\"currentPassword\":\"NotCurrent1\",\"newPassword\":\"NewPass0rd1\"}", token);
        assertThat(wrongCurrent.status()).isEqualTo(401);

        ApiResult changed = put("/api/users/me/password",
                "{\"currentPassword\":\"Passw0rd1\",\"newPassword\":\"NewPass0rd1\"}", token);
        assertThat(changed.status()).isEqualTo(204);

        assertThat(post("/api/auth/login", "{\"email\":\"carl@example.com\",\"password\":\"NewPass0rd1\"}", null)
                .status()).isEqualTo(200);
    }

    @Test
    void forgotAndResetPasswordFlow() throws Exception {
        registerVerified( json("dora@example.com", "OldPass0rd", "Dora Pham", null), null);

        ApiResult forgot = post("/api/auth/forgot-password", "{\"email\":\"dora@example.com\"}", null);
        assertThat(forgot.status()).isEqualTo(200);

        String link = mail.getLastPasswordResetLink();
        assertThat(link).isNotNull();
        String token = link.substring(link.indexOf("token=") + "token=".length());

        ApiResult reset = post("/api/auth/reset-password",
                "{\"token\":\"" + token + "\",\"newPassword\":\"Reset0Pass\"}", null);
        assertThat(reset.status()).isEqualTo(200);

        assertThat(post("/api/auth/login", "{\"email\":\"dora@example.com\",\"password\":\"Reset0Pass\"}", null)
                .status()).isEqualTo(200);

        ApiResult reused = post("/api/auth/reset-password",
                "{\"token\":\"" + token + "\",\"newPassword\":\"Reused0Pass\"}", null);
        assertThat(reused.status()).isEqualTo(401);
    }

    @Test
    void adminCanListAndLockAccountsWhileCustomerCannot() throws Exception {
        User admin = new User();
        admin.setEmail("admin@3tcoffee.local");
        admin.setPasswordHash(encoder.encode("Admin0Pass"));
        admin.setFullName("Site Admin");
        admin.setRole(UserRole.ADMIN);
        users.save(admin);

        ApiResult register = registerVerified( json("erin@example.com", "Passw0rd1", "Erin Vu", null), null);
        long customerId = register.body().get("user").get("id").asLong();
        String customerToken = register.body().get("accessToken").asText();

        ApiResult deniedList = get("/api/users", customerToken);
        assertThat(deniedList.status()).withFailMessage("body=" + deniedList.raw()).isEqualTo(403);

        ApiResult list = get("/api/users?q=erin", adminLoginToken());
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.body().get("content").size()).isEqualTo(1);
        assertThat(list.body().get("content").get(0).get("role").asText()).isEqualTo("CUSTOMER");

        assertThat(get("/api/users?role=ADMIN", adminLoginToken()).body().get("content").size()).isEqualTo(1);
        assertThat(get("/api/users?role=CUSTOMER&q=erin", adminLoginToken()).body().get("content").size()).isEqualTo(1);
        assertThat(get("/api/users?status=LOCKED", adminLoginToken()).body().get("content").size()).isEqualTo(0);
        assertThat(get("/api/users?role=BOGUS", adminLoginToken()).status()).isEqualTo(400);

        ApiResult locked = put("/api/users/" + customerId + "/status", "{\"status\":\"LOCKED\"}", adminLoginToken());
        assertThat(locked.status()).isEqualTo(200);
        assertThat(locked.body().get("status").asText()).isEqualTo("LOCKED");

        assertThat(post("/api/auth/login", "{\"email\":\"erin@example.com\",\"password\":\"Passw0rd1\"}", null)
                .status()).isEqualTo(403);
        assertThat(get("/api/users?status=LOCKED", adminLoginToken()).body().get("content").size()).isEqualTo(1);
    }

    @Test
    void adminCanChangeRolesAndInvalidatePreviousSessions() throws Exception {
        User admin = new User();
        admin.setEmail("admin@3tcoffee.local");
        admin.setPasswordHash(encoder.encode("Admin0Pass"));
        admin.setFullName("Site Admin");
        admin.setRole(UserRole.ADMIN);
        admin = users.save(admin);
        String adminToken = adminLoginToken();

        ApiResult registered = registerVerified(json("role@example.com", "Passw0rd1", "Role User", null), null);
        long id = registered.body().get("user").get("id").asLong();
        String path = "/api/users/" + id + "/role";
        String customerToken = registered.body().get("accessToken").asText();
        String oldRefresh = registered.body().get("refreshToken").asText();

        assertThat(put(path, "{\"role\":\"ADMIN\"}", null).status()).isEqualTo(401);
        assertThat(put(path, "{\"role\":\"ADMIN\"}", customerToken).status()).isEqualTo(403);
        assertThat(put(path, "{\"role\":\"OWNER\"}", adminToken).status()).isEqualTo(400);
        assertThat(put(path, "{}", adminToken).status()).isEqualTo(400);
        assertThat(put("/api/users/" + admin.getId() + "/role", "{\"role\":\"CUSTOMER\"}", adminToken).status()).isEqualTo(400);
        assertThat(put("/api/users/999999/role", "{\"role\":\"ADMIN\"}", adminToken).status()).isEqualTo(404);
        assertThat(get("/api/users/me/session", customerToken).status()).isEqualTo(204);

        ApiResult promoted = put(path, "{\"role\":\"ADMIN\"}", adminToken);
        assertThat(promoted.status()).isEqualTo(200);
        assertThat(promoted.body().get("role").asText()).isEqualTo("ADMIN");
        assertThat(get("/api/users/me/session", customerToken).status()).isEqualTo(401);
        assertThat(post("/api/auth/refresh", "{\"refreshToken\":\"" + oldRefresh + "\"}", null).status()).isEqualTo(401);

        ApiResult login = post("/api/auth/login", "{\"email\":\"role@example.com\",\"password\":\"Passw0rd1\"}", null);
        assertThat(login.status()).isEqualTo(200);
        assertThat(login.body().get("user").get("roles").get(0).asText()).isEqualTo("ADMIN");
        String promotedToken = login.body().get("accessToken").asText();
        assertThat(get("/api/users", promotedToken).status()).isEqualTo(200);
        assertThat(put(path, "{\"role\":\"ADMIN\"}", adminToken).status()).isEqualTo(200);
        assertThat(get("/api/users/me/session", promotedToken).status()).isEqualTo(204);

        assertThat(put(path, "{\"role\":\"CUSTOMER\"}", adminToken).body().get("role").asText()).isEqualTo("CUSTOMER");
        assertThat(get("/api/users/me/session", promotedToken).status()).isEqualTo(401);
        assertThat(put(path, "{\"role\":\"ADMIN\"}", promotedToken).status()).isEqualTo(401);
        assertThat(put(path, "{\"role\":\"ADMIN\"}", adminToken).status()).isEqualTo(200);
        assertThat(get("/api/users/me/session", promotedToken).status()).isEqualTo(401);
    }

    @Test
    void deliveryAddressIsSavedUpdatedRefreshedAndPreservedWhenBlank() throws Exception {
        ApiResult registered = registerVerified( """
                {"email":"address@example.com","password":"Passw0rd1","fullName":"Address User",
                 "deliveryAddress":"  12 Nguyen Trai, Phuong Ben Thanh, TP.HCM  "}
                """, null);
        assertThat(registered.status()).isEqualTo(201);
        assertThat(registered.body().get("user").has("deliveryAddress")).isTrue();
        assertThat(registered.body().get("user").get("deliveryAddress").asText())
                .isEqualTo("12 Nguyen Trai, Phuong Ben Thanh, TP.HCM");
        String access = registered.body().get("accessToken").asText();
        ApiResult updated = put("/api/users/me", """
                {"fullName":"Address User","phone":"0901234567",
                 "deliveryAddress":"  25 Le Loi, Phuong Ben Thanh, TP.HCM  "}
                """, access);
        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.body().get("deliveryAddress").asText())
                .isEqualTo("25 Le Loi, Phuong Ben Thanh, TP.HCM");
        assertThat(get("/api/users/me", access).body().get("deliveryAddress").asText())
                .isEqualTo("25 Le Loi, Phuong Ben Thanh, TP.HCM");
        ApiResult refreshed = post("/api/auth/refresh", "{\"refreshToken\":\""
                + registered.body().get("refreshToken").asText() + "\"}", null);
        assertThat(refreshed.status()).isEqualTo(200);
        assertThat(refreshed.body().get("user").get("deliveryAddress").asText())
                .isEqualTo("25 Le Loi, Phuong Ben Thanh, TP.HCM");
        ApiResult loggedIn = post("/api/auth/login",
                "{\"email\":\"address@example.com\",\"password\":\"Passw0rd1\"}", null);
        assertThat(loggedIn.body().get("user").get("deliveryAddress").asText())
                .isEqualTo("25 Le Loi, Phuong Ben Thanh, TP.HCM");
        ApiResult cleared = put("/api/users/me",
                "{\"fullName\":\"Address User\",\"deliveryAddress\":\"   \"}", access);
        assertThat(cleared.status()).isEqualTo(200);
        assertThat(cleared.body().get("deliveryAddress").asText()).isEqualTo("25 Le Loi, Phuong Ben Thanh, TP.HCM");
        assertThat(get("/api/users/me", access).body().get("deliveryAddress").asText()).isEqualTo("25 Le Loi, Phuong Ben Thanh, TP.HCM");
    }

    @Test
    void deliveryAddressLongerThan500CharactersIsRejected() throws Exception {
        String longAddress = "x".repeat(501);
        ApiResult invalidRegistration = registerVerified( """
                {"email":"long-address@example.com","password":"Passw0rd1","fullName":"Address User",
                 "deliveryAddress":"%s"}
                """.formatted(longAddress), null);
        assertThat(invalidRegistration.status()).isEqualTo(400);
        ApiResult registered = registerVerified(
                json("short-address@example.com", "Passw0rd1", "Address User", null), null);
        String access = registered.body().get("accessToken").asText();
        ApiResult invalidUpdate = put("/api/users/me",
                "{\"fullName\":\"Address User\",\"deliveryAddress\":\"" + longAddress + "\"}", access);
        assertThat(invalidUpdate.status()).isEqualTo(400);
        assertThat(get("/api/users/me", access).body().get("deliveryAddress").isNull()).isTrue();
    }

    @Test
    void profileRejectsInvalidNamesAndPhonesWithoutChangingStoredData() throws Exception {
        ApiResult registered = registerVerified(json("validation@example.com", "Passw0rd1", "Original Name", null), null);
        String access = registered.body().get("accessToken").asText();
        for (String name : new String[]{"", "   ", "A".repeat(151), "A".repeat(256)}) {
            ApiResult result = put("/api/users/me", om.writeValueAsString(java.util.Map.of(
                    "fullName", name, "phone", "0348901578")), access);
            assertThat(result.status()).as("name length %s", name.length()).isEqualTo(400);
        }
        for (String phone : new String[]{"123", "1234567890123456", "09abc1234567", "09+12345678", "+", "() ---", "123456789" + "-".repeat(22)}) {
            ApiResult result = put("/api/users/me", om.writeValueAsString(java.util.Map.of(
                    "fullName", "Changed Name", "phone", phone)), access);
            assertThat(result.status()).as("phone %s", phone).isEqualTo(400);
        }
        ApiResult saved = get("/api/users/me", access);
        assertThat(saved.body().get("fullName").asText()).isEqualTo("Original Name");
        assertThat(saved.body().get("phone").isNull()).isTrue();
    }

    @Test
    void profileNormalizesOptionalFieldsAndPersistsBoundaryValues() throws Exception {
        ApiResult registered = registerVerified(json("normalized@example.com", "Passw0rd1", "Original Name", null), null);
        String access = registered.body().get("accessToken").asText();
        for (String phone : new String[]{"0348901578", "+84 348 901 578", "(034) 890-1578", "123456789", "123456789012345", "123456789" + "-".repeat(21)}) {
            ApiResult result = put("/api/users/me", om.writeValueAsString(java.util.Map.of(
                    "fullName", "  Lê Minh Tân  ", "phone", "  " + phone + "  ", "deliveryAddress", "  Ha Noi  ")), access);
            assertThat(result.status()).as("phone %s", phone).isEqualTo(200);
            ApiResult saved = get("/api/users/me", access);
            assertThat(saved.body().get("fullName").asText()).isEqualTo("Lê Minh Tân");
            assertThat(saved.body().get("phone").asText()).isEqualTo(phone);
            assertThat(saved.body().get("deliveryAddress").asText()).isEqualTo("Ha Noi");
            assertThat(saved.body().get("email").asText()).isEqualTo("normalized@example.com");
        }
        ApiResult boundary = put("/api/users/me", om.writeValueAsString(java.util.Map.of(
                "fullName", "A".repeat(150), "deliveryAddress", "B".repeat(500))), access);
        assertThat(boundary.status()).isEqualTo(200);
        assertThat(get("/api/users/me", access).body().get("deliveryAddress").asText()).hasSize(500);
        for (String body : new String[]{
                "{\"fullName\":\"Name\",\"phone\":\"   \",\"deliveryAddress\":\"   \"}",
                "{\"fullName\":\"Name\",\"phone\":null,\"deliveryAddress\":null}",
                "{\"fullName\":\"Name\"}"}) {
            assertThat(put("/api/users/me", body, access).status()).isEqualTo(200);
            ApiResult saved = get("/api/users/me", access);
            assertThat(saved.body().get("phone").asText()).isEqualTo("123456789" + "-".repeat(21));
            assertThat(saved.body().get("deliveryAddress").asText()).isEqualTo("B".repeat(500));
        }
    }

    private String adminLoginToken() throws Exception {
        ApiResult login = post("/api/auth/login",
                "{\"email\":\"admin@3tcoffee.local\",\"password\":\"Admin0Pass\"}", null);
        assertThat(login.status()).isEqualTo(200);
        return login.body().get("accessToken").asText();
    }

    private String json(String email, String password, String fullName, String phone) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"email\":\"").append(email).append('"');
        sb.append(",\"password\":\"").append(password).append('"');
        sb.append(",\"fullName\":\"").append(fullName).append('"');
        if (phone != null) {
            sb.append(",\"phone\":\"").append(phone).append('"');
        }
        sb.append('}');
        return sb.toString();
    }
    private record ApiResult(int status, JsonNode body, String raw) {

    }

    private ApiResult registerVerified(String payload, String bearer) throws Exception {
        ApiResult response = post("/api/auth/register", payload, bearer);
        if (response.status() != 202) return response;
        String email = response.body().get("email").asText();
        String id = response.body().get("registrationId").asText();
        return post("/api/auth/register/verify", om.writeValueAsString(java.util.Map.of(
                "registrationId", id, "otp", registrationMail.codeFor(email))), null);
    }

    private ApiResult post(String path, String payload, String bearer) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url(path)))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload));
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        return exchange(builder);
    }

    private ApiResult get(String path, String bearer) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url(path)));
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        return exchange(builder);
    }

    private ApiResult put(String path, String payload, String bearer) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url(path)))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(payload));
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        return exchange(builder);
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private ApiResult exchange(HttpRequest.Builder builder) throws Exception {
        HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        String responseBody = response.body() == null || response.body().isBlank()
                ? "{}"
                : response.body();
        return new ApiResult(response.statusCode(), om.readTree(responseBody), responseBody);
    }
}
