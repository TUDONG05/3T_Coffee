package threet.coffee.identity.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class GoogleAuthDtos {
    public record LoginRequest(@NotBlank @Size(max = 12000) String credential) {
        @Override
        public String toString() { return "GoogleLoginRequest[credential=REDACTED]"; }
    }
    public record Configuration(boolean enabled, String clientId) {}
    public record Challenge(String nonce) {
        @Override
        public String toString() { return "GoogleChallenge[nonce=REDACTED]"; }
    }
    public record VerifiedIdentity(String subject, String email, String name, String picture) {}

    private GoogleAuthDtos() {}
}
