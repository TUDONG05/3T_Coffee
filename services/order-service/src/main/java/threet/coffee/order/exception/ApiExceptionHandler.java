package threet.coffee.order.exception;

import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(OrderExceptions.OrderNotFoundException.class)
    public ProblemDetail handleNotFound(OrderExceptions.OrderNotFoundException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        pd.setType(URI.create("https://3tcoffee.vn/errors/order-not-found"));
        pd.setTitle("Đơn hàng không tồn tại");
        return pd;
    }

    @ExceptionHandler(OrderExceptions.OrderBadRequestException.class)
    public ProblemDetail handleBadRequest(OrderExceptions.OrderBadRequestException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setType(URI.create("https://3tcoffee.vn/errors/bad-request"));
        pd.setTitle("Yêu cầu đơn hàng không hợp lệ");
        return pd;
    }

    @ExceptionHandler(OrderExceptions.OrderConflictException.class)
    public ProblemDetail handleConflict(OrderExceptions.OrderConflictException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        pd.setType(URI.create("https://3tcoffee.vn/errors/conflict"));
        pd.setTitle("Xung đột đơn hàng");
        return pd;
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
        pd.setType(URI.create("https://3tcoffee.vn/errors/forbidden"));
        pd.setTitle("Không có quyền truy cập");
        return pd;
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail handleResponseStatus(ResponseStatusException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(ex.getStatusCode(), ex.getReason() != null ? ex.getReason() : ex.getMessage());
        pd.setType(URI.create("https://3tcoffee.vn/errors/service-error"));
        return pd;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .reduce((a, b) -> a + "; " + b)
                .orElse("Dữ liệu không hợp lệ");
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        pd.setType(URI.create("https://3tcoffee.vn/errors/validation-failed"));
        pd.setTitle("Dữ liệu đầu vào không hợp lệ");
        return pd;
    }
}
