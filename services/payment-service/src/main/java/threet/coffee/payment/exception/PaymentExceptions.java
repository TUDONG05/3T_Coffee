package threet.coffee.payment.exception;

public final class PaymentExceptions {
    private PaymentExceptions() {}

    public static class PaymentNotFoundException extends RuntimeException {
        public PaymentNotFoundException(String message) {
            super(message);
        }
    }

    public static class PaymentConflictException extends RuntimeException {
        public PaymentConflictException(String message) {
            super(message);
        }
    }

    public static class PaymentBadRequestException extends RuntimeException {
        public PaymentBadRequestException(String message) {
            super(message);
        }
    }
}
