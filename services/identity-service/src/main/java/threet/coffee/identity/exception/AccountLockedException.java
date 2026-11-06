package threet.coffee.identity.exception;

public class AccountLockedException extends RuntimeException {

    public AccountLockedException() {
        super("Account is locked");
    }
}
