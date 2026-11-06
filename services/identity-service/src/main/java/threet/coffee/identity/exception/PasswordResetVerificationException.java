package threet.coffee.identity.exception;

import org.springframework.http.HttpStatus;

public class PasswordResetVerificationException extends RuntimeException {
    private final HttpStatus status;
    private final long retryAfterSeconds;

    public PasswordResetVerificationException(HttpStatus status, String message) {
        this(status, message, 0);
    }

    public PasswordResetVerificationException(HttpStatus status, String message, long retryAfterSeconds) {
        super(message);
        this.status = status;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public HttpStatus getStatus() { return status; }
    public long getRetryAfterSeconds() { return retryAfterSeconds; }
}
