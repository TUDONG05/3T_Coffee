package threet.coffee.identity.support;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import threet.coffee.identity.exception.RegistrationVerificationException;
import threet.coffee.identity.service.LoggingMailService;
import threet.coffee.identity.service.MailPort;

@TestConfiguration
public class TestMailConfiguration {
    @Bean @Primary
    CapturingMailPort capturingMailPort(LoggingMailService resetMail) { return new CapturingMailPort(resetMail); }

    public static class CapturingMailPort implements MailPort {
        private final LoggingMailService resetMail;
        private final Map<String, String> codes = new ConcurrentHashMap<>();
        private volatile boolean failing;
        public CapturingMailPort(LoggingMailService resetMail) { this.resetMail = resetMail; }
        @Override
        public void sendPasswordReset(String to, String resetLink) { resetMail.sendPasswordReset(to, resetLink); }
        @Override
        public void sendRegistrationOtp(String to, String otp) {
            if (failing) throw new RegistrationVerificationException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể gửi mã.");
            codes.put(to, otp);
        }
        @Override
        public void sendPasswordResetOtp(String to, String otp) {
            if (failing) throw new threet.coffee.identity.exception.PasswordResetVerificationException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể gửi mã.");
            codes.put(to, otp);
        }
        public String codeFor(String email) { return codes.get(email); }
        public void setFailing(boolean value) { failing = value; }
        public void reset() { codes.clear(); failing = false; }
    }
}
