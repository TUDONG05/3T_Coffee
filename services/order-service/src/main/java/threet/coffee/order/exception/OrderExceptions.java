package threet.coffee.order.exception;

public final class OrderExceptions {
    private OrderExceptions() {}

    public static class OrderNotFoundException extends RuntimeException {
        public OrderNotFoundException(String message) {
            super(message);
        }
    }

    public static class OrderBadRequestException extends RuntimeException {
        public OrderBadRequestException(String message) {
            super(message);
        }
    }

    public static class OrderConflictException extends RuntimeException {
        public OrderConflictException(String message) {
            super(message);
        }
    }
}
