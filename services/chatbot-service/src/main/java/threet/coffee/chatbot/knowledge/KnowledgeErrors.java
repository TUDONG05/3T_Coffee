package threet.coffee.chatbot.knowledge;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.bind.MethodArgumentNotValidException;
@RestControllerAdvice public class KnowledgeErrors {
    @ExceptionHandler(ResponseStatusException.class) public ResponseEntity<ProblemDetail> status(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(ProblemDetail.forStatusAndDetail(ex.getStatusCode(),ex.getReason()==null?"Yêu cầu không hợp lệ.":ex.getReason()));
    }
    @ExceptionHandler(MaxUploadSizeExceededException.class) public ResponseEntity<ProblemDetail> oversized() {
        return ResponseEntity.status(413).body(ProblemDetail.forStatusAndDetail(HttpStatus.PAYLOAD_TOO_LARGE,"Tệp vượt quá giới hạn 10 MB."));
    }
    @ExceptionHandler(MethodArgumentNotValidException.class) public ResponseEntity<ProblemDetail> invalid() {
        return ResponseEntity.badRequest().body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,"Thông tin không hợp lệ. Kiểm tra tiêu đề, mô tả hoặc nội dung tra cứu."));
    }
}
