package threet.coffee.identity.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.identity.dto.AuthDtos.LoginRequest;
import threet.coffee.identity.dto.AuthDtos.TokenResponse;
import threet.coffee.identity.dto.AuthDtos.UserInfo;
import threet.coffee.identity.entity.PasswordResetToken;
import threet.coffee.identity.entity.RefreshToken;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.entity.UserStatus;
import threet.coffee.identity.exception.AccountLockedException;
import threet.coffee.identity.exception.InvalidCredentialsException;
import threet.coffee.identity.exception.InvalidResetTokenException;
import threet.coffee.identity.repository.PasswordResetTokenRepository;
import threet.coffee.identity.repository.UserRepository;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TokenService tokenService;
    private final PasswordResetTokenRepository resetTokens;
    private final MailPort mailPort;
    private final String resetBaseUrl;

    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService,
                       TokenService tokenService, PasswordResetTokenRepository resetTokens, MailPort mailPort,
                       @Value("${identity.password-reset.base-url:https://3tcoffee.example/reset-password}") String resetBaseUrl) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.tokenService = tokenService;
        this.resetTokens = resetTokens;
        this.mailPort = mailPort;
        this.resetBaseUrl = resetBaseUrl;
    }

    @Transactional
    public TokenResponse login(LoginRequest request) {
        User user = users.findByEmailIgnoreCase(request.email().trim())
                .orElseThrow(InvalidCredentialsException::new);
        if (user.getGoogleSub() != null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new AccountLockedException();
        }
        return issueTokens(user);
    }

    @Transactional
    public TokenResponse refresh(String refreshToken) {
        RefreshToken stored = tokenService.findUsable(refreshToken);
        if (stored == null) {
            throw new InvalidCredentialsException();
        }
        tokenService.revoke(stored);
        User user = stored.getUser();
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new AccountLockedException();
        }
        return issueTokens(user);
    }

    @Transactional
    public void logout(String refreshToken) {
        RefreshToken stored = tokenService.findUsable(refreshToken);
        if (stored != null) {
            tokenService.revoke(stored);
        }
    }

    @Transactional
    public void forgotPassword(String email) {
        users.findByEmailIgnoreCase(email.trim()).filter(user -> user.getGoogleSub() == null).ifPresent(user -> {
            String token = randomToken();
            PasswordResetToken entity = new PasswordResetToken();
            entity.setUser(user);
            entity.setTokenHash(hash(token));
            entity.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(30));
            resetTokens.save(entity);
            mailPort.sendPasswordReset(user.getEmail(), resetBaseUrl + "?token=" + token);
        });
    }

    @Transactional
    public void resetPassword(String token, String newPassword) {
        PasswordResetToken entity = resetTokens.findByTokenHash(hash(token))
                .filter(PasswordResetToken::isUsable)
                .filter(value -> value.getUser().getGoogleSub() == null)
                .orElseThrow(InvalidResetTokenException::new);
        User user = entity.getUser();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        users.save(user);
        entity.setUsedAt(LocalDateTime.now(ZoneOffset.UTC));
        resetTokens.save(entity);
        tokenService.revokeAllForUser(user.getId());
    }

    public java.security.PublicKey getPublicKey() {
        return jwtService.getPublicKey();
    }

    TokenResponse issueTokens(User user) {
        String accessToken = jwtService.issueAccessToken(user);
        String refreshToken = tokenService.issue(user);
        UserInfo info = new UserInfo(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(), user.getDeliveryAddress(),
                List.of(user.getRole().name()), user.getGoogleSub() == null);
        return new TokenResponse(accessToken, refreshToken, jwtService.accessTtlSeconds(), info);
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private String hash(String token) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

}
