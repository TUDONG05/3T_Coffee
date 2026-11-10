package threet.coffee.payment.exception;

import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(PaymentExceptions.PaymentNotFoundException.class)
    public ProblemDetail handleNotFound(PaymentExceptions.PaymentNotFoundException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        pd.setType(URI.create("https://3tcoffee.vn/errors/not-found"));
        pd.setTitle("Giao dịch không tồn tại");
        return pd;
    }

    @ExceptionHandler(PaymentExceptions.PaymentConflictException.class)
    public ProblemDetail handleConflict(PaymentExceptions.PaymentConflictException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        pd.setType(URI.create("https://3tcoffee.vn/errors/conflict"));
        pd.setTitle("Xung đột giao dịch");
        return pd;
    }

    @ExceptionHandler(PaymentExceptions.PaymentBadRequestException.class)
    public ProblemDetail handleBadRequest(PaymentExceptions.PaymentBadRequestException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        pd.setType(URI.create("https://3tcoffee.vn/errors/bad-request"));
        pd.setTitle("Yêu cầu thanh toán không hợp lệ");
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
