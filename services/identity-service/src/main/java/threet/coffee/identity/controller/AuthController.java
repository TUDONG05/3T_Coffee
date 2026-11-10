package threet.coffee.identity.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import threet.coffee.identity.dto.AuthDtos.ForgotPasswordRequest;
import threet.coffee.identity.dto.AuthDtos.LoginRequest;
import threet.coffee.identity.dto.AuthDtos.LogoutRequest;
import threet.coffee.identity.dto.AuthDtos.MessageResponse;
import threet.coffee.identity.dto.AuthDtos.PublicKeyResponse;
import threet.coffee.identity.dto.AuthDtos.RefreshRequest;
import threet.coffee.identity.dto.AuthDtos.RegisterRequest;
import threet.coffee.identity.dto.AuthDtos.ResetPasswordRequest;
import threet.coffee.identity.dto.AuthDtos.TokenResponse;
import threet.coffee.identity.service.AuthService;
import threet.coffee.identity.service.RegistrationService;
import threet.coffee.identity.dto.AuthDtos.PasswordResetConfirmRequest;
import threet.coffee.identity.dto.AuthDtos.PasswordResetOtpRequest;
import threet.coffee.identity.dto.AuthDtos.PasswordResetOtpResponse;
import threet.coffee.identity.dto.AuthDtos.PasswordResetResendRequest;
import threet.coffee.identity.dto.AuthDtos.PasswordResetVerifyOtpRequest;
import threet.coffee.identity.dto.AuthDtos.PasswordResetVerifyOtpResponse;
import threet.coffee.identity.dto.AuthDtos.PendingRegistrationResponse;
import threet.coffee.identity.dto.AuthDtos.RegistrationResendRequest;
import threet.coffee.identity.dto.AuthDtos.RegistrationVerifyRequest;
import threet.coffee.identity.dto.AuthDtos.ResetPasswordRequest;
import threet.coffee.identity.dto.AuthDtos.TokenResponse;
import threet.coffee.identity.service.AuthService;
import threet.coffee.identity.service.PasswordResetOtpService;
import threet.coffee.identity.service.RegistrationService;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final RegistrationService registrations;
    private final PasswordResetOtpService passwordResetOtpService;

    public AuthController(AuthService authService, RegistrationService registrations,
                          PasswordResetOtpService passwordResetOtpService) {
        this.authService = authService;
        this.registrations = registrations;
        this.passwordResetOtpService = passwordResetOtpService;
    }

    @GetMapping("/public-key")
    public PublicKeyResponse getPublicKey() {
        String base64 = java.util.Base64.getEncoder().encodeToString(authService.getPublicKey().getEncoded());
        return new PublicKeyResponse("RS256", base64);
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PendingRegistrationResponse register(@Valid @RequestBody RegisterRequest request) {
        try {
            return registrations.start(request);
        } catch (org.springframework.dao.DataIntegrityViolationException | org.springframework.dao.ConcurrencyFailureException ex) {
            throw registrationConflict();
        }
    }

    @PostMapping("/register/verify")
    @ResponseStatus(HttpStatus.CREATED)
    public TokenResponse verifyRegistration(@Valid @RequestBody RegistrationVerifyRequest request) {
        try {
            return registrations.verify(request.registrationId(), request.otp());
        } catch (org.springframework.dao.DataIntegrityViolationException | org.springframework.dao.ConcurrencyFailureException ex) {
            throw registrationConflict();
        }
    }

    @PostMapping("/register/resend")
    public PendingRegistrationResponse resendRegistration(@Valid @RequestBody RegistrationResendRequest request) {
        return registrations.resend(request.registrationId());
    }

    private static threet.coffee.identity.exception.RegistrationVerificationException registrationConflict() {
        return new threet.coffee.identity.exception.RegistrationVerificationException(HttpStatus.CONFLICT,
                "Thông tin đăng ký đã thay đổi. Vui lòng thử lại.");
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody LogoutRequest request) {
        authService.logout(request.refreshToken());
    }

    @PostMapping("/forgot-password")
    public MessageResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request.email());
        return new MessageResponse("If the email exists, a reset link has been sent.");
    }

    @PostMapping("/forgot-password/otp")
    public PasswordResetOtpResponse requestPasswordResetOtp(@Valid @RequestBody PasswordResetOtpRequest request) {
        return passwordResetOtpService.start(request);
    }

    @PostMapping("/forgot-password/verify-otp")
    public PasswordResetVerifyOtpResponse verifyPasswordResetOtp(@Valid @RequestBody PasswordResetVerifyOtpRequest request) {
        return passwordResetOtpService.verify(request);
    }

    @PostMapping("/forgot-password/resend-otp")
    public PasswordResetOtpResponse resendPasswordResetOtp(@Valid @RequestBody PasswordResetResendRequest request) {
        return passwordResetOtpService.resend(request);
    }

    @PostMapping("/forgot-password/reset")
    public MessageResponse confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request) {
        return passwordResetOtpService.confirm(request);
    }

    @PostMapping("/reset-password")
    public MessageResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request.token(), request.newPassword());
        return new MessageResponse("Password has been reset.");
    }
}
