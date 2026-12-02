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

    public static class PaymentUnauthorizedException extends RuntimeException {
        public PaymentUnauthorizedException(String message) {
            super(message);
        }
    }

    public static class PaymentGatewayException extends RuntimeException {
        public PaymentGatewayException(String message) {
            super(message);
        }

        public PaymentGatewayException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
