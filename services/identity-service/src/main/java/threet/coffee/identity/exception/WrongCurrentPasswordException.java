package threet.coffee.identity.exception;

public class WrongCurrentPasswordException extends RuntimeException {

    public WrongCurrentPasswordException() {
        super("Current password is incorrect");
    }
}
