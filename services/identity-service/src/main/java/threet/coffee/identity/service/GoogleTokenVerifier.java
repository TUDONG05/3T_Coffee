package threet.coffee.identity.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import threet.coffee.identity.dto.GoogleAuthDtos.VerifiedIdentity;
import threet.coffee.identity.exception.GoogleAuthenticationException;
import threet.coffee.identity.exception.GoogleLoginUnavailableException;

public class GoogleTokenVerifier {
    private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");
    private final String clientId;
    private final JwtDecoder decoder;

    public GoogleTokenVerifier(String clientId, JwtDecoder decoder) {
        this.clientId = clientId == null ? "" : clientId.trim();
        this.decoder = decoder;
    }

    public boolean isEnabled() { return !clientId.isEmpty(); }
    public String getClientId() { return clientId; }

    public VerifiedIdentity verify(String credential, String expectedNonce) {
        if (!isEnabled()) throw new GoogleLoginUnavailableException();
        try {
            Jwt jwt = decoder.decode(credential);
            Instant now = Instant.now();
            String nonce = jwt.getClaimAsString("nonce");
            String email = jwt.getClaimAsString("email");
            String subject = jwt.getSubject();
            String issuer = jwt.getClaimAsString("iss");
            String authorizedParty = jwt.getClaimAsString("azp");
            if (issuer == null || !ISSUERS.contains(issuer)
                    || jwt.getAudience() == null || !jwt.getAudience().contains(clientId)
                    || (authorizedParty != null && !clientId.equals(authorizedParty))
                    || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(now.minusSeconds(60))
                    || jwt.getIssuedAt() == null || jwt.getIssuedAt().isAfter(now.plusSeconds(60))
                    || !Boolean.TRUE.equals(jwt.getClaims().get("email_verified"))
                    || subject == null || subject.isBlank() || subject.length() > 255
                    || !subject.matches("[A-Za-z0-9_-]+")
                    || email == null || email.length() > 254 || !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")
                    || nonce == null || expectedNonce == null || expectedNonce.isBlank()
                    || !MessageDigest.isEqual(nonce.getBytes(StandardCharsets.UTF_8),
                            expectedNonce.getBytes(StandardCharsets.UTF_8))) {
                throw new GoogleAuthenticationException();
            }
            String name = jwt.getClaimAsString("name");
            if (name == null || name.isBlank()) name = email.substring(0, email.indexOf('@'));
            name = name.trim();
            if (name.length() > 150) name = name.substring(0, 150);
            return new VerifiedIdentity(subject, email.trim().toLowerCase(Locale.ROOT), name, safePicture(jwt.getClaimAsString("picture")));
        } catch (JwtException | IllegalArgumentException ex) {
            throw new GoogleAuthenticationException();
        }
    }

    /** Only https images served from Google's own domain are kept, so the browser never loads arbitrary third-party URLs. */
    private static String safePicture(String picture) {
        if (picture == null || picture.length() > 500) return null;
        try {
            java.net.URI uri = java.net.URI.create(picture);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && host != null && host.endsWith(".googleusercontent.com") ? picture : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
