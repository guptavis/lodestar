package com.lodestar.ranking;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.List;

@RestController
public class ArticleChatController {

    private final UserService users;
    private final ArticleChatService chats;
    private final ObjectMapper objectMapper;

    public ArticleChatController(UserService users, ArticleChatService chats, ObjectMapper objectMapper) {
        this.users = users;
        this.chats = chats;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/api/items/{articleId}/chat")
    public List<ArticleChatRepository.ChatMessage> history(
            @PathVariable long articleId, Authentication authentication) {
        User user = users.currentUser(authentication);
        return chats.history(user.id(), articleId);
    }

    @PostMapping(value = "/api/items/{articleId}/chat", produces = "application/x-ndjson")
    public StreamingResponseBody send(@PathVariable long articleId,
                                      @RequestBody ChatRequest request,
                                      Authentication authentication) {
        User user = users.currentUser(authentication);
        ArticleChatService.ChatReply reply = chats.respond(user.id(), articleId, request.message());
        return StreamingResponses.ndjson(reply.chunks(), reply.persist(), objectMapper);
    }

    public record ChatRequest(String message) {
    }
}
