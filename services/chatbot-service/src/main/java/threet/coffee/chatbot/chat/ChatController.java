package threet.coffee.chatbot.chat;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/chat")
public class ChatController {
    private final ChatService service;
    private final ChatAccessGuard guard;
    private final ChatClientAddress addresses;

    public ChatController(ChatService service,ChatAccessGuard guard,ChatClientAddress addresses) {
        this.service=service; this.guard=guard; this.addresses=addresses;
    }

    @PostMapping("/messages")
    public ChatDtos.Response send(@Valid @RequestBody ChatDtos.Request request,HttpServletRequest http) {
        service.validate(request);
        try (var ignored=guard.acquire(addresses.resolve(http))) {
            return service.reply(request);
        }
    }
}
