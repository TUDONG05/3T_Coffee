package threet.coffee.chatbot.chat;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import threet.coffee.chatbot.admin.AdminChat;
import threet.coffee.chatbot.config.AuthUser;

@RestController
@RequestMapping("/api/chat")
public class ChatController {
    private final ChatService service;
    private final ChatAccessGuard guard;
    private final ChatClientAddress addresses;
    private final AdminChat adminChat;

    public ChatController(ChatService service,ChatAccessGuard guard,ChatClientAddress addresses,AdminChat adminChat) {
        this.service=service; this.guard=guard; this.addresses=addresses; this.adminChat=adminChat;
    }

    @PostMapping("/messages")
    public ChatDtos.Response send(@Valid @RequestBody ChatDtos.Request request,@AuthenticationPrincipal AuthUser user,HttpServletRequest http) {
        service.validate(request);
        // One assistant for everyone: the verified role, not the page or a client flag, decides whether it may use admin tools.
        if (AdminChat.isAdmin(user)) return adminChat.reply(request,user,http);
        try (var ignored=guard.acquire(addresses.resolve(http))) {
            return service.reply(request);
        }
    }
}
