package threet.coffee.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import threet.coffee.identity.exception.GoogleAuthenticationException;

class GoogleTokenVerifierTest {
    @Test
    void acceptsSignedVerifiedIdentityAndNormalizesEmail() throws Exception {
        var identity = GoogleTestTokens.verifier().verify(
                GoogleTestTokens.token(Map.of("email", "User@Example.com")), "test-nonce");
        assertThat(identity.subject()).isEqualTo("google-sub-123");
        assertThat(identity.email()).isEqualTo("user@example.com");
        assertThat(identity.name()).isEqualTo("Google Test User");
    }

    static Stream<Arguments> invalidClaims() {
        return Stream.of(
                Arguments.of("aud", "attacker.apps.googleusercontent.com"),
                Arguments.of("aud", null),
                Arguments.of("azp", "attacker.apps.googleusercontent.com"),
                Arguments.of("iss", "https://attacker.example.com"),
                Arguments.of("iss", null),
                Arguments.of("exp", Date.from(Instant.now().minusSeconds(300))),
                Arguments.of("exp", null),
                Arguments.of("iat", Date.from(Instant.now().plusSeconds(300))),
                Arguments.of("iat", null),
                Arguments.of("sub", ""),
                Arguments.of("sub", null),
                Arguments.of("email_verified", false),
                Arguments.of("email_verified", "true"),
                Arguments.of("email_verified", null),
                Arguments.of("email", "not-an-email"),
                Arguments.of("email", null),
                Arguments.of("nonce", null),
                Arguments.of("nonce", "different-nonce"));
    }

    @ParameterizedTest(name = "reject invalid {0}: {1}")
    @MethodSource("invalidClaims")
    void rejectsInvalidClaims(String claim, Object value) throws Exception {
        Map<String, Object> overrides = new HashMap<>();
        overrides.put(claim, value);
        String token = GoogleTestTokens.token(overrides);
        assertThatThrownBy(() -> GoogleTestTokens.verifier().verify(token, "test-nonce"))
                .isInstanceOf(GoogleAuthenticationException.class);
    }

    @Test
    void rejectsTamperedSignatureAndMalformedCredentials() throws Exception {
        String signed = GoogleTestTokens.token(Map.of());
        String[] parts = signed.split("\\.");
        String tampered = parts[0] + "." + parts[1] + "." + (parts[2].startsWith("A") ? "B" : "A")
                + parts[2].substring(1);
        assertThatThrownBy(() -> GoogleTestTokens.verifier().verify(tampered, "test-nonce"))
                .isInstanceOf(GoogleAuthenticationException.class);
        assertThatThrownBy(() -> GoogleTestTokens.verifier().verify("not-a-jwt", "test-nonce"))
                .isInstanceOf(GoogleAuthenticationException.class);
    }
}
