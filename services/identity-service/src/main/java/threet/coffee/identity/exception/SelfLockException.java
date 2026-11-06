package threet.coffee.identity.exception;

public class SelfLockException extends RuntimeException {

    public SelfLockException() {
        super("Cannot lock your own account");
    }
}
