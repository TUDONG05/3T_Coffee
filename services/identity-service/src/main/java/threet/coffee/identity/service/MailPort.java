package threet.coffee.identity.service;

public interface MailPort {

    void sendPasswordReset(String to, String resetLink);

    void sendRegistrationOtp(String to, String otp);

    void sendPasswordResetOtp(String to, String otp);
}
