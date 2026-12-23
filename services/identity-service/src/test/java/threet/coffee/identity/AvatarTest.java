package threet.coffee.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.repository.UserAvatarRepository;
import threet.coffee.identity.repository.UserRepository;
import threet.coffee.identity.service.JwtService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AvatarTest {

    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired UserAvatarRepository avatars;
    @Autowired JwtService jwt;

    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper om = new ObjectMapper();
    private User user;
    private String token;

    @BeforeEach
    void createUser() {
        user = new User();
        user.setEmail("avatar-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setFullName("Avatar Tester");
        user = users.save(user);
        token = jwt.issueAccessToken(user);
    }

    @AfterEach
    void cleanUp() {
        avatars.deleteAll();
        users.deleteAll();
    }

    @Test
    void uploadServeAndRemoveAvatar() throws Exception {
        byte[] png = png();
        HttpResponse<String> uploaded = upload("me.png", png);
        assertThat(uploaded.statusCode()).isEqualTo(200);
        String url = om.readTree(uploaded.body()).get("avatarUrl").asText();
        assertThat(url).startsWith("/api/users/me/avatar?v=");

        HttpResponse<byte[]> served = send("GET", "/api/users/me/avatar", null, null, HttpResponse.BodyHandlers.ofByteArray());
        assertThat(served.statusCode()).isEqualTo(200);
        assertThat(served.headers().firstValue("Content-Type")).hasValue("image/png");
        assertThat(served.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
        assertThat(served.body()).isEqualTo(png);
        assertThat(profile().get("avatarUrl").asText()).isEqualTo(url);

        HttpResponse<String> removed = send("DELETE", "/api/users/me/avatar", null, null, HttpResponse.BodyHandlers.ofString());
        assertThat(removed.statusCode()).isEqualTo(200);
        assertThat(om.readTree(removed.body()).get("avatarUrl").isNull()).isTrue();
        assertThat(send("GET", "/api/users/me/avatar", null, null, HttpResponse.BodyHandlers.ofString()).statusCode())
                .isEqualTo(404);
    }

    @Test
    void rejectsNonImagesAndOversizedFiles() throws Exception {
        HttpResponse<String> notImage = upload("evil.png", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
        assertThat(notImage.statusCode()).isEqualTo(400);
        assertThat(om.readTree(notImage.body()).get("detail").asText()).contains("JPG, PNG");

        byte[] huge = new byte[2 * 1024 * 1024 + 10];
        System.arraycopy(png(), 0, huge, 0, 8);
        HttpResponse<String> tooLarge = upload("big.png", huge);
        assertThat(tooLarge.statusCode()).isEqualTo(400);
        assertThat(om.readTree(tooLarge.body()).get("detail").asText()).contains("2 MB");
        assertThat(avatars.count()).isZero();
    }

    @Test
    void googlePictureIsTheDefaultUntilAPhotoIsUploaded() throws Exception {
        user.setGooglePictureUrl("https://lh3.googleusercontent.com/a/photo");
        users.save(user);
        assertThat(profile().get("avatarUrl").asText()).isEqualTo("https://lh3.googleusercontent.com/a/photo");

        assertThat(upload("me.png", png()).statusCode()).isEqualTo(200);
        assertThat(profile().get("avatarUrl").asText()).startsWith("/api/users/me/avatar?v=");

        send("DELETE", "/api/users/me/avatar", null, null, HttpResponse.BodyHandlers.ofString());
        assertThat(profile().get("avatarUrl").asText()).isEqualTo("https://lh3.googleusercontent.com/a/photo");
    }

    @Test
    void avatarEndpointsRequireAuthentication() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/users/me/avatar")).GET().build();
        assertThat(client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);
    }

    private JsonNode profile() throws Exception {
        return om.readTree(send("GET", "/api/users/me", null, null, HttpResponse.BodyHandlers.ofString()).body());
    }

    private HttpResponse<String> upload(String filename, byte[] content) throws Exception {
        String boundary = "----avatar" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + filename
                + "\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(content);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return send("PUT", "/api/users/me/avatar", HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()),
                "multipart/form-data; boundary=" + boundary, HttpResponse.BodyHandlers.ofString());
    }

    private <T> HttpResponse<T> send(String method, String path, HttpRequest.BodyPublisher body, String contentType,
                                     HttpResponse.BodyHandler<T> handler) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + token)
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : body);
        if (contentType != null) builder.header("Content-Type", contentType);
        return client.send(builder.build(), handler);
    }

    private static byte[] png() throws Exception {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
