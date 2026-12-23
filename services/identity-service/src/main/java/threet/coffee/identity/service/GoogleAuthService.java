package threet.coffee.identity.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.identity.dto.AuthDtos.TokenResponse;
import threet.coffee.identity.dto.GoogleAuthDtos.VerifiedIdentity;
import threet.coffee.identity.entity.GoogleLoginChallenge;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.entity.UserStatus;
import threet.coffee.identity.exception.AccountLockedException;
import threet.coffee.identity.exception.GoogleAccountConflictException;
import threet.coffee.identity.exception.GoogleAuthenticationException;
import threet.coffee.identity.exception.GoogleLoginUnavailableException;
import threet.coffee.identity.repository.GoogleLoginChallengeRepository;
import threet.coffee.identity.repository.UserRepository;

@Service
public class GoogleAuthService {
    private final GoogleTokenVerifier verifier;
    private final GoogleLoginChallengeRepository challenges;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final AuthService auth;
    private final SecureRandom random = new SecureRandom();

    public GoogleAuthService(GoogleTokenVerifier verifier, GoogleLoginChallengeRepository challenges,
                             UserRepository users, PasswordEncoder encoder, AuthService auth) {
        this.verifier = verifier;
        this.challenges = challenges;
        this.users = users;
        this.encoder = encoder;
        this.auth = auth;
    }

    @Transactional
    public String createChallenge() {
        if (!verifier.isEnabled()) throw new GoogleLoginUnavailableException();
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        challenges.deleteByExpiresAtBefore(now);
        String nonce = randomToken();
        GoogleLoginChallenge challenge = new GoogleLoginChallenge();
        challenge.setNonceHash(hash(nonce));
        challenge.setExpiresAt(now.plusMinutes(10));
        challenges.save(challenge);
        return nonce;
    }

    @Transactional
    public TokenResponse login(String credential, String nonce) {
        if (!verifier.isEnabled()) throw new GoogleLoginUnavailableException();
        if (nonce == null || !nonce.matches("[A-Za-z0-9_-]{43}")) throw new GoogleAuthenticationException();
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        GoogleLoginChallenge challenge = challenges.findForUpdate(hash(nonce))
                .filter(value -> value.getUsedAt() == null && value.getExpiresAt().isAfter(now))
                .orElseThrow(GoogleAuthenticationException::new);
        VerifiedIdentity identity = verifier.verify(credential, nonce);
        User user = users.findByGoogleSub(identity.subject()).orElse(null);
        if (user == null) {
            // Email alone is not sufficient proof to link an existing password account.
            if (users.existsByEmailIgnoreCase(identity.email())) throw new GoogleAccountConflictException();
            user = new User();
            user.setEmail(identity.email());
            user.setGoogleSub(identity.subject());
            user.setFullName(identity.name());
            // Google-only users never authenticate or recover through this unknown local password.
            user.setPasswordHash(encoder.encode(randomToken()));
            user = users.save(user);
        }
        if (user.getStatus() == UserStatus.LOCKED) throw new AccountLockedException();
        if (!user.getEmail().equalsIgnoreCase(identity.email())) {
            User emailOwner = users.findByEmailIgnoreCase(identity.email()).orElse(null);
            if (emailOwner != null && !emailOwner.getId().equals(user.getId())) throw new GoogleAccountConflictException();
            user.setEmail(identity.email());
            users.saveAndFlush(user);
        }
        if (!java.util.Objects.equals(user.getGooglePictureUrl(), identity.picture())) {
            user.setGooglePictureUrl(identity.picture());
            users.save(user);
        }
        challenge.setUsedAt(now);
        challenges.save(challenge);
        return auth.issueTokens(user);
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String nonce) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(nonce.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
