package threet.coffee.identity.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public final class AuthDtos {

    public record RegisterRequest(
            @NotBlank @jakarta.validation.constraints.Email @jakarta.validation.constraints.Size(max = 254) String email,
            @NotBlank @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                    message = "Password must be 8-64 characters with at least one letter and one digit")
            String password,
            @NotBlank @jakarta.validation.constraints.Size(max = 150) String fullName,
            @jakarta.validation.constraints.Size(max = 30) String phone,
            @jakarta.validation.constraints.Size(max = 500, message = "Delivery address must not exceed 500 characters")
            String deliveryAddress) {
        @Override
        public String toString() { return "RegisterRequest[email=REDACTED,password=REDACTED]"; }
    }

    public record PendingRegistrationResponse(String registrationId, String email, long expiresIn, long retryAfter) {
        @Override
        public String toString() { return "PendingRegistrationResponse[registrationId=REDACTED]"; }
    }

    public record RegistrationVerifyRequest(
            @NotBlank @jakarta.validation.constraints.Size(max = 36) String registrationId,
            @NotBlank @Pattern(regexp = "[0-9]{6}", message = "OTP must contain six digits") String otp) {
        @Override
        public String toString() { return "RegistrationVerifyRequest[otp=REDACTED]"; }
    }

    public record RegistrationResendRequest(
            @NotBlank @jakarta.validation.constraints.Size(max = 36) String registrationId) {
        @Override
        public String toString() { return "RegistrationResendRequest[registrationId=REDACTED]"; }
    }

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {
    }

    public record RefreshRequest(@NotBlank String refreshToken) {
    }

    public record LogoutRequest(@NotBlank String refreshToken) {
    }

    public record ForgotPasswordRequest(@NotBlank String email) {
    }

    public record PublicKeyResponse(String algorithm, String publicKey) {
    }

    public record ResetPasswordRequest(
            @NotBlank String token,
            @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                    message = "Password must be 8-64 characters with at least one letter and one digit")
            String newPassword) {
    }

    public record PasswordResetOtpRequest(
            @NotBlank @jakarta.validation.constraints.Email @jakarta.validation.constraints.Size(max = 254) String email) {
    }

    public record PasswordResetOtpResponse(String resetId, String email, long expiresIn, long retryAfter) {
        @Override
        public String toString() { return "PasswordResetOtpResponse[resetId=REDACTED]"; }
    }

    public record PasswordResetVerifyOtpRequest(
            @NotBlank @jakarta.validation.constraints.Size(max = 36) String resetId,
            @NotBlank @Pattern(regexp = "[0-9]{6}", message = "OTP must contain six digits") String otp) {
        @Override
        public String toString() { return "PasswordResetVerifyOtpRequest[otp=REDACTED]"; }
    }

    public record PasswordResetVerifyOtpResponse(String resetToken, String message) {
        @Override
        public String toString() { return "PasswordResetVerifyOtpResponse[resetToken=REDACTED]"; }
    }

    public record PasswordResetConfirmRequest(
            @NotBlank @jakarta.validation.constraints.Size(max = 36) String resetId,
            @NotBlank String resetToken,
            @NotBlank @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                    message = "Password must be 8-64 characters with at least one letter and one digit") String newPassword) {
        @Override
        public String toString() { return "PasswordResetConfirmRequest[resetId=REDACTED,newPassword=REDACTED]"; }
    }

    public record PasswordResetResendRequest(
            @NotBlank @jakarta.validation.constraints.Size(max = 36) String resetId) {
        @Override
        public String toString() { return "PasswordResetResendRequest[resetId=REDACTED]"; }
    }

    public record UserInfo(long id, String email, String fullName, String phone, String deliveryAddress,
                           java.util.List<String> roles, boolean passwordLoginEnabled, String avatarUrl) {

        public static UserInfo of(threet.coffee.identity.entity.User user) {
            return new UserInfo(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(),
                    user.getDeliveryAddress(), java.util.List.of(user.getRole().name()), user.getGoogleSub() == null,
                    avatarUrl(user));
        }

        /** An uploaded photo wins; otherwise the Google profile picture (if any) is the default. */
        private static String avatarUrl(threet.coffee.identity.entity.User user) {
            if (user.getAvatarUpdatedAt() != null) {
                long version = user.getAvatarUpdatedAt().toInstant(java.time.ZoneOffset.UTC).toEpochMilli();
                return "/api/users/me/avatar?v=" + version;
            }
            return user.getGooglePictureUrl();
        }
    }

    public record TokenResponse(String accessToken, String refreshToken, long expiresIn, UserInfo user) {
        @Override
        public String toString() {
            return "TokenResponse[accessToken=REDACTED, refreshToken=REDACTED, userId=" + user.id() + "]";
        }
    }

    public record MessageResponse(String message) {
    }

    private AuthDtos() {
    }
}
