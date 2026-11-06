package threet.coffee.identity.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.identity.dto.AuthDtos.PendingRegistrationResponse;
import threet.coffee.identity.dto.AuthDtos.RegisterRequest;
import threet.coffee.identity.dto.AuthDtos.TokenResponse;
import threet.coffee.identity.entity.PendingRegistration;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.exception.EmailAlreadyUsedException;
import threet.coffee.identity.exception.RegistrationVerificationException;
import threet.coffee.identity.repository.PendingRegistrationRepository;
import threet.coffee.identity.repository.UserRepository;

@Service
public class RegistrationService {
    private final PendingRegistrationRepository pending;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final MailPort mail;
    private final AuthService auth;
    private final SecureRandom random = new SecureRandom();

    public RegistrationService(PendingRegistrationRepository pending, UserRepository users,
            PasswordEncoder encoder, MailPort mail, AuthService auth) {
        this.pending = pending;
        this.users = users;
        this.encoder = encoder;
        this.mail = mail;
        this.auth = auth;
    }

    @Transactional
    public PendingRegistrationResponse start(RegisterRequest request) {
        LocalDateTime now = now();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) throw new EmailAlreadyUsedException(email);
        PendingRegistration registration = pending.lockByEmail(email).orElseGet(PendingRegistration::new);
        boolean existing = registration.getId() != null;
        resetWindowIfNeeded(registration, now);
        checkBudget(registration, now);
        if (existing && registration.getConsumedAt() == null && registration.getExpiresAt().isAfter(now)) {
            throw new RegistrationVerificationException(HttpStatus.CONFLICT,
                    "Email này đang chờ xác thực. Vui lòng dùng mã đã gửi hoặc thử lại sau khi mã hết hạn.");
        }
        registration.setEmail(email);
        registration.setRegistrationId(UUID.randomUUID().toString());
        registration.setPasswordHash(encoder.encode(request.password()));
        registration.setFullName(request.fullName().trim());
        registration.setPhone(request.phone());
        registration.setDeliveryAddress(request.deliveryAddress());
        registration.setConsumedAt(null);
        sendCode(registration, now);
        return response(registration, now());
    }

    @Transactional(noRollbackFor = RegistrationVerificationException.class)
    public TokenResponse verify(String registrationId, String otp) {
        LocalDateTime now = now();
        PendingRegistration registration = usableRegistration(registrationId);
        if (!registration.getExpiresAt().isAfter(now)) {
            throw invalid("Mã xác thực đã hết hạn. Vui lòng yêu cầu gửi lại mã.");
        }
        checkBudgetForGuess(registration, now);
        if (!encoder.matches(otp, registration.getOtpHash())) {
            registration.setFailedAttempts(registration.getFailedAttempts() + 1);
            pending.save(registration);
            if (registration.getFailedAttempts() >= 5) throw locked(registration, now);
            throw invalid("Mã xác thực chưa đúng. Vui lòng kiểm tra lại.");
        }
        if (users.existsByEmailIgnoreCase(registration.getEmail())) {
            throw new EmailAlreadyUsedException(registration.getEmail());
        }
        User user = new User();
        user.setEmail(registration.getEmail());
        user.setPasswordHash(registration.getPasswordHash());
        user.setFullName(registration.getFullName());
        user.setPhone(registration.getPhone());
        user.setDeliveryAddress(registration.getDeliveryAddress());
        user = users.saveAndFlush(user);
        registration.setConsumedAt(now);
        // Remove reusable registration secrets after the account has been created.
        registration.setOtpHash("consumed");
        registration.setPasswordHash("consumed");
        pending.save(registration);
        return auth.issueTokens(user);
    }

    @Transactional
    public PendingRegistrationResponse resend(String registrationId) {
        LocalDateTime now = now();
        PendingRegistration registration = usableRegistration(registrationId);
        if (users.existsByEmailIgnoreCase(registration.getEmail())) throw new EmailAlreadyUsedException(registration.getEmail());
        resetWindowIfNeeded(registration, now);
        checkBudget(registration, now);
        long wait = secondsUntil(registration.getLastSentAt().plusSeconds(60), now);
        if (wait > 0) {
            throw new RegistrationVerificationException(HttpStatus.TOO_MANY_REQUESTS,
                    "Vui lòng chờ trước khi yêu cầu mã mới.", wait);
        }
        sendCode(registration, now);
        return response(registration, now());
    }

    private PendingRegistration usableRegistration(String id) {
        return pending.lockByRegistrationId(id).filter(row -> row.getConsumedAt() == null)
                .orElseThrow(() -> invalid("Yêu cầu xác thực không còn hợp lệ. Vui lòng đăng ký lại."));
    }

    private void sendCode(PendingRegistration registration, LocalDateTime now) {
        String code;
        do {
            code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        } while (registration.getOtpHash() != null && encoder.matches(code, registration.getOtpHash()));
        registration.setOtpHash(encoder.encode(code));
        registration.setExpiresAt(now.plusMinutes(5));
        registration.setLastSentAt(now);
        registration.setSendCount(registration.getSendCount() + 1);
        // Flush first so a competing initial request loses the unique-email race before sending mail.
        pending.saveAndFlush(registration);
        mail.sendRegistrationOtp(registration.getEmail(), code);
    }

    private static void resetWindowIfNeeded(PendingRegistration registration, LocalDateTime now) {
        if (registration.getWindowStartedAt() == null || !registration.getWindowStartedAt().plusHours(1).isAfter(now)) {
            registration.setWindowStartedAt(now);
            registration.setSendCount(0);
            registration.setFailedAttempts(0);
        }
    }

    private static void checkBudget(PendingRegistration registration, LocalDateTime now) {
        checkBudgetForGuess(registration, now);
        if (registration.getSendCount() >= 5) {
            throw new RegistrationVerificationException(HttpStatus.TOO_MANY_REQUESTS,
                    "Bạn đã yêu cầu quá nhiều mã. Vui lòng thử lại sau.", secondsUntil(registration.getWindowStartedAt().plusHours(1), now));
        }
    }

    private static void checkBudgetForGuess(PendingRegistration registration, LocalDateTime now) {
        if (registration.getFailedAttempts() >= 5) throw locked(registration, now);
    }

    private static RegistrationVerificationException locked(PendingRegistration registration, LocalDateTime now) {
        return new RegistrationVerificationException(HttpStatus.TOO_MANY_REQUESTS,
                "Bạn đã nhập sai mã quá nhiều lần. Vui lòng thử lại sau.", Math.max(1, secondsUntil(registration.getWindowStartedAt().plusHours(1), now)));
    }

    private static RegistrationVerificationException invalid(String message) {
        return new RegistrationVerificationException(HttpStatus.BAD_REQUEST, message);
    }

    private static PendingRegistrationResponse response(PendingRegistration registration, LocalDateTime now) {
        return new PendingRegistrationResponse(registration.getRegistrationId(), registration.getEmail(),
                secondsUntil(registration.getExpiresAt(), now), secondsUntil(registration.getLastSentAt().plusSeconds(60), now));
    }

    private static long secondsUntil(LocalDateTime end, LocalDateTime now) {
        return Math.max(0, (Duration.between(now, end).toMillis() + 999) / 1000);
    }

    private static LocalDateTime now() { return LocalDateTime.now(ZoneOffset.UTC); }
}
