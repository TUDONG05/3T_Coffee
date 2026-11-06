package threet.coffee.identity.exception;

public class GoogleLoginUnavailableException extends RuntimeException {
    public GoogleLoginUnavailableException() {
        super("Google sign-in is currently unavailable.");
    }
}
