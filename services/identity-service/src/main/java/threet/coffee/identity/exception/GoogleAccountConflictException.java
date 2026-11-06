package threet.coffee.identity.exception;

public class GoogleAccountConflictException extends RuntimeException {
    public GoogleAccountConflictException() {
        super("This email already has an account. Sign in with your password.");
    }
}
