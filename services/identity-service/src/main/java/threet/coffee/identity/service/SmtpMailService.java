package threet.coffee.identity.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "identity.mail.enabled", havingValue = "true")
public class SmtpMailService implements MailPort {

    private final JavaMailSender mailSender;
    private final String from;

    public SmtpMailService(JavaMailSender mailSender,
            @Value("${identity.mail.from:}") String from,
            @Value("${spring.mail.username:}") String username) {
        this.mailSender = mailSender;
        this.from = from.isBlank() ? username : from;
    }

    @Override
    public void sendPasswordReset(String to, String resetLink) {
        SimpleMailMessage message = new SimpleMailMessage();
        if (!from.isBlank()) message.setFrom(from);
        message.setTo(to);
        message.setSubject("3T Coffee - Reset your password");
        message.setText("Use the link below to reset your password (valid for 30 minutes):\n" + resetLink);
        mailSender.send(message);
    }

    @Override
    public void sendRegistrationOtp(String to, String otp) {
        if (from.isBlank()) throw mailUnavailable();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject("3T Coffee - Mã xác thực đăng ký");
        message.setText("Mã xác thực đăng ký 3T Coffee của bạn: " + otp
                + "\nMã có hiệu lực trong 5 phút. Không chia sẻ mã này với người khác."
                + "\nNếu bạn không yêu cầu đăng ký, hãy bỏ qua email này.");
        try {
            mailSender.send(message);
        } catch (MailException ex) {
            throw mailUnavailable();
        }
    }

    @Override
    public void sendPasswordResetOtp(String to, String otp) {
        if (from.isBlank()) throw resetMailUnavailable();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject("3T Coffee - Mã xác thực đặt lại mật khẩu");
        message.setText("Mã xác thực đặt lại mật khẩu 3T Coffee của bạn: " + otp
                + "\nMã có hiệu lực trong 5 phút. Không chia sẻ mã này với người khác."
                + "\nNếu bạn không yêu cầu đặt lại mật khẩu, hãy bỏ qua email này.");
        try {
            mailSender.send(message);
        } catch (MailException ex) {
            throw resetMailUnavailable();
        }
    }

    private static threet.coffee.identity.exception.PasswordResetVerificationException resetMailUnavailable() {
        return new threet.coffee.identity.exception.PasswordResetVerificationException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                "Chưa thể gửi mã xác thực. Vui lòng thử lại sau.");
    }

    private static threet.coffee.identity.exception.RegistrationVerificationException mailUnavailable() {
        return new threet.coffee.identity.exception.RegistrationVerificationException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                "Chưa thể gửi mã xác thực. Vui lòng thử lại sau.");
    }
}
