package threet.coffee.chatbot.admin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import threet.coffee.chatbot.chat.ChatAccessGuard;
import threet.coffee.chatbot.chat.ChatDtos;
import threet.coffee.chatbot.config.AuthUser;
import threet.coffee.chatbot.rag.ChatGenerationGateway;

/** Admin-only assistant. Same wire shape as the customer chat so the widget can be reused. */
@RestController
@RequestMapping("/api/admin/chat")
public class AdminChatController {
    public record Response(String answer, List<ChatGenerationGateway.Source> sources, List<ChatGenerationGateway.Product> products,
                           List<String> warnings, List<String> tools) {}

    private final GeminiAdminChatClient client;
    // Its own budget so customer traffic can never starve the operator, and the reverse.
    private final ChatAccessGuard guard = new ChatAccessGuard();

    public AdminChatController(GeminiAdminChatClient client) { this.client = client; }

    @PostMapping("/messages")
    public Response send(@Valid @RequestBody ChatDtos.Request request, @AuthenticationPrincipal AuthUser admin, HttpServletRequest http) {
        List<ChatDtos.Message> history = request.history() == null ? List.of() : request.history();
        if (history.size() > 12 || history.size() % 2 != 0) throw bad();
        int total = request.message().length();
        List<GeminiAdminChatClient.Turn> turns = new java.util.ArrayList<>();
        for (int i = 0; i < history.size(); i++) {
            var message = history.get(i);
            if (!(i % 2 == 0 ? "user" : "assistant").equals(message.role())) throw bad();
            total += message.content().length();
            turns.add(new GeminiAdminChatClient.Turn(message.role(), message.content()));
        }
        if (total > 12000) throw bad();
        try (var ignored = guard.acquire("admin-" + admin.id())) {
            var result = client.generate(request.message(), turns, http.getHeader(HttpHeaders.AUTHORIZATION));
            return new Response(result.answer(), List.of(), List.of(), List.of(), result.tools());
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, ex.getMessage());
        }
    }

    private static ResponseStatusException bad() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tin nhắn hoặc lịch sử hội thoại không hợp lệ.");
    }
}
