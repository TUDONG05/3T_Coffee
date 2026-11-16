package threet.coffee.identity.exception;

public class GoogleAuthenticationException extends RuntimeException {
    public GoogleAuthenticationException() {
        super("Google authentication failed. Please try again.");
    }
}
