package threet.coffee.identity.exception;

import org.springframework.http.HttpStatus;
import threet.coffee.identity.service.AvatarImage;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(RegistrationVerificationException.class)
    ProblemDetail handleRegistration(RegistrationVerificationException ex) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
        detail.setTitle("Registration verification failed");
        if (ex.getRetryAfterSeconds() > 0) detail.setProperty("retryAfterSeconds", ex.getRetryAfterSeconds());
        return detail;
    }

    @ExceptionHandler(PasswordResetVerificationException.class)
    ProblemDetail handlePasswordResetOtp(PasswordResetVerificationException ex) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
        detail.setTitle("Password reset verification failed");
        if (ex.getRetryAfterSeconds() > 0) detail.setProperty("retryAfterSeconds", ex.getRetryAfterSeconds());
        return detail;
    }

    @ExceptionHandler(TurnstileVerificationException.class)
    ProblemDetail handleTurnstile(TurnstileVerificationException ex) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(ex.getStatusCode(), ex.getReason());
        detail.setTitle("Turnstile verification failed");
        return detail;
    }

    @ExceptionHandler(InvalidAvatarException.class)
    ProblemDetail handleInvalidAvatar(InvalidAvatarException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    ProblemDetail handleUploadTooLarge(org.springframework.web.multipart.MaxUploadSizeExceededException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, AvatarImage.tooLarge().getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(fe -> fe.getDefaultMessage())
                .orElse("Validation failed");
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, message);
        detail.setTitle("Bad request");
        return detail;
    }

    @ExceptionHandler({InvalidCredentialsException.class, InvalidResetTokenException.class,
            WrongCurrentPasswordException.class, GoogleAuthenticationException.class})
    ProblemDetail handleUnauthorized(RuntimeException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(AccountLockedException.class)
    ProblemDetail handleLocked(AccountLockedException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler({EmailAlreadyUsedException.class, SelfLockException.class,
            WrongPasswordFormatException.class, IllegalArgumentException.class})
    ProblemDetail handleConflictOrBadRequest(RuntimeException ex) {
        HttpStatus status = ex instanceof EmailAlreadyUsedException ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
        return ProblemDetail.forStatusAndDetail(status, ex.getMessage());
    }

    @ExceptionHandler(UserNotFoundException.class)
    ProblemDetail handleNotFound(UserNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(GoogleAccountConflictException.class)
    ProblemDetail handleGoogleConflict(GoogleAccountConflictException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(GoogleLoginUnavailableException.class)
    ProblemDetail handleGoogleUnavailable(GoogleLoginUnavailableException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    static class WrongPasswordFormatException extends RuntimeException {
        public WrongPasswordFormatException() {
            super("Password must be 8-64 characters with at least one letter and one digit");
        }
    }
}
