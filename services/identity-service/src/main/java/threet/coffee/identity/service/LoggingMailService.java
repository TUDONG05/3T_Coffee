package threet.coffee.identity.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "identity.mail.enabled", matchIfMissing = true, havingValue = "false")
public class LoggingMailService implements MailPort {

    private static final Logger log = LoggerFactory.getLogger(LoggingMailService.class);

    private volatile String lastPasswordResetLink;
    private volatile String lastPasswordResetOtp;

    @Override
    public void sendPasswordReset(String to, String resetLink) {
        lastPasswordResetLink = resetLink;
        log.info("SMTP not configured. Password reset link for {} sent to log instead: {}", to, resetLink);
    }

    public String getLastPasswordResetLink() {
        return lastPasswordResetLink;
    }

    @Override
    public void sendPasswordResetOtp(String to, String otp) {
        lastPasswordResetOtp = otp;
        log.info("SMTP not configured. Password reset OTP for {}: {}", to, otp);
    }

    public String getLastPasswordResetOtp() {
        return lastPasswordResetOtp;
    }

    @Override
    public void sendRegistrationOtp(String to, String otp) {
        throw new threet.coffee.identity.exception.RegistrationVerificationException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                "Chưa thể gửi mã xác thực. Vui lòng thử lại sau.");
    }
}
