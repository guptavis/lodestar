package com.lodestar.ranking;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class FeedbackController {

    private final UserService users;
    private final FeedbackService feedback;

    public FeedbackController(UserService users, FeedbackService feedback) {
        this.users = users;
        this.feedback = feedback;
    }

    @PostMapping("/api/items/{articleId}/feedback")
    public ResponseEntity<Void> feedback(
            @PathVariable long articleId,
            @Valid @RequestBody FeedbackRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        feedback.apply(user.id(), articleId, request.action());
        return ResponseEntity.noContent().build();
    }

    public record FeedbackRequest(
            @NotBlank(message = "action is required")
            String action) {
    }
}
