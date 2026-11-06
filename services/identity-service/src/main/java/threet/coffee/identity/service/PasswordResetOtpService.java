package threet.coffee.identity.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.identity.dto.AuthDtos.MessageResponse;
import threet.coffee.identity.dto.AuthDtos.PasswordResetConfirmRequest;
import threet.coffee.identity.dto.AuthDtos.PasswordResetOtpRequest;
import threet.coffee.identity.dto.AuthDtos.PasswordResetOtpResponse;
import threet.coffee.identity.dto.AuthDtos.PasswordResetResendRequest;
import threet.coffee.identity.dto.AuthDtos.PasswordResetVerifyOtpRequest;
import threet.coffee.identity.dto.AuthDtos.PasswordResetVerifyOtpResponse;
import threet.coffee.identity.entity.PendingPasswordReset;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.entity.UserStatus;
import threet.coffee.identity.exception.AccountLockedException;
import threet.coffee.identity.exception.GoogleAccountConflictException;
import threet.coffee.identity.exception.PasswordResetVerificationException;
import threet.coffee.identity.exception.UserNotFoundException;
import threet.coffee.identity.repository.PendingPasswordResetRepository;
import threet.coffee.identity.repository.UserRepository;

@Service
public class PasswordResetOtpService {

    private final PendingPasswordResetRepository pending;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final MailPort mail;
    private final TokenService tokenService;
    private final SecureRandom random = new SecureRandom();

    public PasswordResetOtpService(PendingPasswordResetRepository pending, UserRepository users,
                                   PasswordEncoder encoder, MailPort mail, TokenService tokenService) {
        this.pending = pending;
        this.users = users;
        this.encoder = encoder;
        this.mail = mail;
        this.tokenService = tokenService;
    }

    @Transactional
    public PasswordResetOtpResponse start(PasswordResetOtpRequest request) {
        LocalDateTime now = now();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        User user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new PasswordResetVerificationException(HttpStatus.NOT_FOUND, "Email này chưa được đăng ký trong hệ thống."));
        if (user.getGoogleSub() != null) {
            throw new GoogleAccountConflictException();
        }
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new AccountLockedException();
        }

        PendingPasswordReset reset = pending.lockByEmail(email).orElseGet(PendingPasswordReset::new);
        resetWindowIfNeeded(reset, now);
        checkBudget(reset, now);

        reset.setEmail(email);
        reset.setResetId(UUID.randomUUID().toString());
        reset.setResetTokenHash(null);
        reset.setOtpVerifiedAt(null);
        reset.setConsumedAt(null);
        reset.setFailedAttempts(0);

        sendCode(reset, now);
        return response(reset, now());
    }

    @Transactional(noRollbackFor = PasswordResetVerificationException.class)
    public PasswordResetVerifyOtpResponse verify(PasswordResetVerifyOtpRequest request) {
        LocalDateTime now = now();
        PendingPasswordReset reset = usableReset(request.resetId());
        if (!reset.getExpiresAt().isAfter(now)) {
            throw invalid("Mã xác thực đã hết hạn. Vui lòng yêu cầu gửi lại mã.");
        }
        checkBudgetForGuess(reset, now);

        if (!encoder.matches(request.otp(), reset.getOtpHash())) {
            reset.setFailedAttempts(reset.getFailedAttempts() + 1);
            pending.save(reset);
            if (reset.getFailedAttempts() >= 5) throw locked(reset, now);
            throw invalid("Mã xác thực chưa đúng. Vui lòng kiểm tra lại.");
        }

        byte[] tokenBytes = new byte[32];
        random.nextBytes(tokenBytes);
        String resetToken = HexFormat.of().formatHex(tokenBytes);

        reset.setResetTokenHash(encoder.encode(resetToken));
        reset.setOtpVerifiedAt(now);
        // Extend validity by 15 minutes for entering the new password
        reset.setExpiresAt(now.plusMinutes(15));
        pending.save(reset);

        return new PasswordResetVerifyOtpResponse(resetToken, "Mã xác thực hợp lệ. Vui lòng nhập mật khẩu mới.");
    }

    @Transactional
    public PasswordResetOtpResponse resend(PasswordResetResendRequest request) {
        LocalDateTime now = now();
        PendingPasswordReset reset = usableReset(request.resetId());
        resetWindowIfNeeded(reset, now);
        checkBudget(reset, now);

        long wait = secondsUntil(reset.getLastSentAt().plusSeconds(60), now);
        if (wait > 0) {
            throw new PasswordResetVerificationException(HttpStatus.TOO_MANY_REQUESTS,
                    "Vui lòng chờ trước khi yêu cầu mã mới.", wait);
        }

        reset.setResetTokenHash(null);
        reset.setOtpVerifiedAt(null);
        reset.setFailedAttempts(0);
        sendCode(reset, now);
        return response(reset, now());
    }

    @Transactional
    public MessageResponse confirm(PasswordResetConfirmRequest request) {
        LocalDateTime now = now();
        PendingPasswordReset reset = usableReset(request.resetId());
        if (reset.getOtpVerifiedAt() == null || reset.getResetTokenHash() == null) {
            throw invalid("Yêu cầu chưa được xác thực OTP. Vui lòng xác thực trước.");
        }
        if (!reset.getExpiresAt().isAfter(now)) {
            throw invalid("Phiên đặt lại mật khẩu đã hết hạn. Vui lòng thực hiện lại từ đầu.");
        }
        if (!encoder.matches(request.resetToken(), reset.getResetTokenHash())) {
            throw invalid("Mã bảo mật không hợp lệ. Vui lòng thử lại.");
        }

        User user = users.findByEmailIgnoreCase(reset.getEmail())
                .orElseThrow(() -> new PasswordResetVerificationException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng."));

        user.setPasswordHash(encoder.encode(request.newPassword()));
        users.save(user);

        reset.setConsumedAt(now);
        reset.setOtpHash("consumed");
        reset.setResetTokenHash("consumed");
        pending.save(reset);

        tokenService.revokeAllForUser(user.getId());

        return new MessageResponse("Đặt lại mật khẩu thành công. Bạn có thể đăng nhập bằng mật khẩu mới.");
    }

    private PendingPasswordReset usableReset(String resetId) {
        return pending.lockByResetId(resetId).filter(row -> row.getConsumedAt() == null)
                .orElseThrow(() -> invalid("Yêu cầu không còn hợp lệ hoặc đã hoàn tất. Vui lòng thử lại từ đầu."));
    }

    private void sendCode(PendingPasswordReset reset, LocalDateTime now) {
        String code;
        do {
            code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        } while (reset.getOtpHash() != null && encoder.matches(code, reset.getOtpHash()));
        reset.setOtpHash(encoder.encode(code));
        reset.setExpiresAt(now.plusMinutes(5));
        reset.setLastSentAt(now);
        reset.setSendCount(reset.getSendCount() + 1);

        pending.saveAndFlush(reset);
        mail.sendPasswordResetOtp(reset.getEmail(), code);
    }

    private static void resetWindowIfNeeded(PendingPasswordReset reset, LocalDateTime now) {
        if (reset.getWindowStartedAt() == null || !reset.getWindowStartedAt().plusHours(1).isAfter(now)) {
            reset.setWindowStartedAt(now);
            reset.setSendCount(0);
            reset.setFailedAttempts(0);
        }
    }

    private static void checkBudget(PendingPasswordReset reset, LocalDateTime now) {
        checkBudgetForGuess(reset, now);
        if (reset.getSendCount() >= 5) {
            throw new PasswordResetVerificationException(HttpStatus.TOO_MANY_REQUESTS,
                    "Bạn đã yêu cầu quá nhiều mã. Vui lòng thử lại sau.", secondsUntil(reset.getWindowStartedAt().plusHours(1), now));
        }
    }

    private static void checkBudgetForGuess(PendingPasswordReset reset, LocalDateTime now) {
        if (reset.getFailedAttempts() >= 5) throw locked(reset, now);
    }

    private static PasswordResetVerificationException locked(PendingPasswordReset reset, LocalDateTime now) {
        return new PasswordResetVerificationException(HttpStatus.TOO_MANY_REQUESTS,
                "Bạn đã nhập sai mã quá nhiều lần. Vui lòng thử lại sau.", Math.max(1, secondsUntil(reset.getWindowStartedAt().plusHours(1), now)));
    }

    private static PasswordResetVerificationException invalid(String message) {
        return new PasswordResetVerificationException(HttpStatus.BAD_REQUEST, message);
    }

    private static PasswordResetOtpResponse response(PendingPasswordReset reset, LocalDateTime now) {
        return new PasswordResetOtpResponse(reset.getResetId(), reset.getEmail(),
                secondsUntil(reset.getExpiresAt(), now), secondsUntil(reset.getLastSentAt().plusSeconds(60), now));
    }

    private static long secondsUntil(LocalDateTime end, LocalDateTime now) {
        return Math.max(0, (Duration.between(now, end).toMillis() + 999) / 1000);
    }

    private static LocalDateTime now() { return LocalDateTime.now(ZoneOffset.UTC); }
}
