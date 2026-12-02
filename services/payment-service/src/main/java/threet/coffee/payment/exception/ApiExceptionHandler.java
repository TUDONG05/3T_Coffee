package threet.coffee.payment.exception;

import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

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

    @ExceptionHandler(PaymentExceptions.PaymentUnauthorizedException.class)
    public ProblemDetail handleUnauthorized(PaymentExceptions.PaymentUnauthorizedException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
        pd.setType(URI.create("https://3tcoffee.vn/errors/unauthorized"));
        pd.setTitle("Xác thực thanh toán thất bại");
        return pd;
    }

    @ExceptionHandler(PaymentExceptions.PaymentGatewayException.class)
    public ProblemDetail handleGatewayError(PaymentExceptions.PaymentGatewayException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, ex.getMessage());
        pd.setType(URI.create("https://3tcoffee.vn/errors/payment-gateway"));
        pd.setTitle("Cổng thanh toán tạm gián đoạn");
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
        pd.setType(URI.create("https://3tcoffee.vn/errors/status"));
        return pd;
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation in payment service: {}", ex.getMostSpecificCause().getMessage());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Xung đột dữ liệu giao dịch. Vui lòng thử lại.");
        pd.setType(URI.create("https://3tcoffee.vn/errors/conflict"));
        pd.setTitle("Xung đột dữ liệu");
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

    @ExceptionHandler(NoResourceFoundException.class)
    public ProblemDetail handleNoResource(NoResourceFoundException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Không tìm thấy tài nguyên yêu cầu.");
        pd.setType(URI.create("https://3tcoffee.vn/errors/not-found"));
        return pd;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGeneric(Exception ex) {
        log.error("Unhandled payment error", ex);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Lỗi hệ thống thanh toán.");
        pd.setType(URI.create("https://3tcoffee.vn/errors/internal"));
        pd.setTitle("Lỗi hệ thống");
        return pd;
    }
}
