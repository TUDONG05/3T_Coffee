package threet.coffee.identity.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import threet.coffee.identity.dto.AuthDtos.TokenResponse;
import threet.coffee.identity.dto.GoogleAuthDtos.Challenge;
import threet.coffee.identity.dto.GoogleAuthDtos.Configuration;
import threet.coffee.identity.dto.GoogleAuthDtos.LoginRequest;
import threet.coffee.identity.service.GoogleAuthService;
import threet.coffee.identity.service.GoogleTokenVerifier;
import threet.coffee.identity.exception.GoogleAccountConflictException;

@RestController
@RequestMapping("/api/auth/google")
public class GoogleAuthController {
    private static final String COOKIE = "3t_google_nonce";
    private final GoogleAuthService auth;
    private final GoogleTokenVerifier verifier;

    public GoogleAuthController(GoogleAuthService auth, GoogleTokenVerifier verifier) {
        this.auth = auth;
        this.verifier = verifier;
    }

    @GetMapping("/config")
    public Configuration configuration(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return new Configuration(verifier.isEnabled(), verifier.getClientId());
    }

    @PostMapping(value = "/challenge", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Challenge challenge(HttpServletRequest request, HttpServletResponse response) {
        String nonce = auth.createChallenge();
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(nonce, Duration.ofMinutes(10), request));
        return new Challenge(nonce);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public TokenResponse login(@Valid @RequestBody LoginRequest body,
            @CookieValue(name = COOKIE, required = false) String nonce,
            HttpServletRequest request, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO, request));
        try {
            return auth.login(body.credential(), nonce);
        } catch (DataIntegrityViolationException ex) {
            // The failed service transaction has rolled back. Retry once in a fresh transaction:
            // another device may have just created this same Google subject.
            try {
                return auth.login(body.credential(), nonce);
            } catch (DataIntegrityViolationException retryFailure) {
                throw new GoogleAccountConflictException();
            }
        }
    }

    private String cookie(String value, Duration duration, HttpServletRequest request) {
        return ResponseCookie.from(COOKIE, value).httpOnly(true).secure(request.isSecure())
                .sameSite("Strict").path("/api/auth/google").maxAge(duration).build().toString();
    }
}
