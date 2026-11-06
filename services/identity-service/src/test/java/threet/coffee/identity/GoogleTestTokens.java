package threet.coffee.identity;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import threet.coffee.identity.service.GoogleTokenVerifier;

public final class GoogleTestTokens {
    public static final String CLIENT_ID = "test-client.apps.googleusercontent.com";
    private static final KeyPair KEYS = keys();

    public static GoogleTokenVerifier verifier() {
        return new GoogleTokenVerifier(CLIENT_ID,
                NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEYS.getPublic()).build());
    }

    public static String token(String subject, String email, String nonce) throws Exception {
        return token(Map.of("sub", subject, "email", email, "nonce", nonce));
    }

    public static String token(Map<String, Object> overrides) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com").audience(CLIENT_ID).subject("google-sub-123")
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300)))
                .claim("email", "google-user@example.com").claim("email_verified", true)
                .claim("name", "Google Test User").claim("nonce", "test-nonce");
        overrides.forEach(claims::claim);
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).build(), claims.build());
        jwt.sign(new RSASSASigner(KEYS.getPrivate()));
        return jwt.serialize();
    }

    private static KeyPair keys() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private GoogleTestTokens() {}
}
