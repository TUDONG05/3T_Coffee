package threet.coffee.chatbot.chat;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import threet.coffee.chatbot.rag.ChatGenerationGateway;

public final class ChatDtos {
    private ChatDtos() {}

    public record Message(@NotBlank String role, @NotBlank @Size(max=2000) String content) {}
    public record Request(@NotBlank @Size(max=2000) String message,
                          @Size(max=12) List<@Valid Message> history) {}
    public record Response(String answer, List<ChatGenerationGateway.Source> sources,
                           List<ChatGenerationGateway.Product> products, List<String> warnings) {}
}
