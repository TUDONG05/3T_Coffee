package threet.coffee.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import threet.coffee.identity.exception.RegistrationVerificationException;
import threet.coffee.identity.service.LoggingMailService;
import threet.coffee.identity.service.SmtpMailService;

class RegistrationMailTest {
    @Test
    void smtpSendsSixDigitCodeWithUsernameAsFallbackFrom() {
        JavaMailSender sender = mock(JavaMailSender.class);
        SmtpMailService mail = new SmtpMailService(sender, "", "sender@gmail.com");
        mail.sendRegistrationOtp("recipient@example.com", "012345");
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(captor.capture());
        SimpleMailMessage message = captor.getValue();
        assertThat(message.getFrom()).isEqualTo("sender@gmail.com");
        assertThat(message.getTo()).containsExactly("recipient@example.com");
        assertThat(message.getText()).contains("012345", "5 phút");
        assertThat(message.getSubject()).contains("3T Coffee");
    }

    @Test
    void smtpErrorsAreGenericAndNeverExposeConnectionOrCredentialDetails() {
        JavaMailSender sender = mock(JavaMailSender.class);
        doThrow(new MailSendException("smtp-password-sensitive")).when(sender).send(any(SimpleMailMessage.class));
        SmtpMailService mail = new SmtpMailService(sender, "sender@gmail.com", "sender@gmail.com");
        assertThatThrownBy(() -> mail.sendRegistrationOtp("recipient@example.com", "012345"))
                .isInstanceOf(RegistrationVerificationException.class)
                .hasMessageNotContaining("smtp-password-sensitive");
    }

    @Test
    void disabledSmtpDoesNotLogOrPretendToDeliverAnOtp() {
        assertThatThrownBy(() -> new LoggingMailService().sendRegistrationOtp("recipient@example.com", "012345"))
                .isInstanceOf(RegistrationVerificationException.class)
                .hasMessageNotContaining("012345");
    }
}
