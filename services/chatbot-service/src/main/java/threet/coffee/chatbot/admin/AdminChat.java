package threet.coffee.chatbot.admin;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import threet.coffee.chatbot.chat.ChatAccessGuard;
import threet.coffee.chatbot.chat.ChatDtos;
import threet.coffee.chatbot.config.AuthUser;

/**
 * Answers chat messages from administrators with the tool-using assistant. The chat endpoint chooses this path
 * from the caller's verified role; the tools forward the admin's own bearer token, so downstream services still
 * enforce ADMIN authorization themselves.
 */
@Component
public class AdminChat {
    private final GeminiAdminChatClient client;
    // Its own budget so customer traffic can never starve the operator, and the reverse.
    private final ChatAccessGuard guard = new ChatAccessGuard();

    public AdminChat(GeminiAdminChatClient client) { this.client = client; }

    public static boolean isAdmin(AuthUser user) {
        return user != null && user.roles() != null && user.roles().stream().anyMatch(role -> "ADMIN".equals(role) || "ROLE_ADMIN".equals(role));
    }

    /** The request has already been validated by the chat service. */
    public ChatDtos.Response reply(ChatDtos.Request request, AuthUser admin, HttpServletRequest http) {
        List<GeminiAdminChatClient.Turn> turns = new ArrayList<>();
        if (request.history() != null) {
            for (var message : request.history()) turns.add(new GeminiAdminChatClient.Turn(message.role(), message.content()));
        }
        try (var ignored = guard.acquire("admin-" + admin.id())) {
            var result = client.generate(request.message(), turns, http.getHeader(HttpHeaders.AUTHORIZATION));
            return new ChatDtos.Response(result.answer(), List.of(), result.products(), List.of());
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, ex.getMessage());
        }
    }
}
