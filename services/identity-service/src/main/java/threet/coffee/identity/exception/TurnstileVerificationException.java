package threet.coffee.identity.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class TurnstileVerificationException extends ResponseStatusException {
    public TurnstileVerificationException(HttpStatus status, String detail) {
        super(status, detail);
    }
}
