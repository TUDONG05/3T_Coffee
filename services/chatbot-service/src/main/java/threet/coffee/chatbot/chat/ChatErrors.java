package threet.coffee.chatbot.chat;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes=ChatController.class)
public class ChatErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ProblemDetail> status(ResponseStatusException ex) {
        var builder=ResponseEntity.status(ex.getStatusCode());
        if(ex.getStatusCode().value()==429) builder.header("Retry-After","60");
        return builder.body(ProblemDetail.forStatusAndDetail(
                ex.getStatusCode(),ex.getReason()==null?"Chưa thể gửi tin nhắn. Vui lòng thử lại.":ex.getReason()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class,HttpMessageNotReadableException.class})
    ResponseEntity<ProblemDetail> invalid() {
        return ResponseEntity.badRequest().body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Tin nhắn hoặc lịch sử hội thoại không hợp lệ. Mỗi tin nhắn tối đa 2.000 ký tự."));
    }
}
