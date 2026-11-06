package threet.coffee.identity.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import threet.coffee.identity.service.TurnstileVerifier;

@RestController
public class TurnstileController {
    private final TurnstileVerifier verifier;

    public TurnstileController(TurnstileVerifier verifier) { this.verifier = verifier; }

    @GetMapping("/api/auth/turnstile/config")
    public ResponseEntity<Configuration> configuration() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Configuration(verifier.isEnabled(), verifier.getSiteKey()));
    }

    public record Configuration(boolean enabled, String siteKey) {}
}
