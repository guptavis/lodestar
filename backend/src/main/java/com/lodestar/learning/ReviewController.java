package com.lodestar.learning;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import com.lodestar.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReviewController {

    private final UserService users;
    private final ReviewService reviews;

    public ReviewController(UserService users, ReviewService reviews) {
        this.users = users;
        this.reviews = reviews;
    }

    @GetMapping("/api/review")
    public ReviewService.ReviewQueue queue(
            @RequestParam(defaultValue = "10") int limit,
            Authentication authentication) {
        if (limit < 1 || limit > 20) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "limit must be between 1 and 20");
        }
        User user = users.currentUser(authentication);
        return reviews.queue(user.id(), limit);
    }

    @GetMapping("/api/review/practice")
    public ReviewService.PracticeQueue practiceQueue(
            @RequestParam(defaultValue = "10") int limit,
            Authentication authentication) {
        if (limit < 1 || limit > 20) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "limit must be between 1 and 20");
        }
        User user = users.currentUser(authentication);
        return reviews.practiceQueue(user.id(), limit);
    }

    @PostMapping("/api/learning/questions/{questionId}/answer")
    public ReviewService.AnswerResult answer(
            @PathVariable long questionId,
            @RequestBody AnswerRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        return reviews.answer(
                user.id(),
                questionId,
                request.selectedIndex(),
                Boolean.TRUE.equals(request.practice()));
    }

    @GetMapping("/api/learning/overview")
    public ReviewService.Overview overview(Authentication authentication) {
        User user = users.currentUser(authentication);
        return reviews.overview(user.id());
    }

    @GetMapping("/api/learning/recall-health")
    public ReviewService.RecallHealth recallHealth(Authentication authentication) {
        User user = users.currentUser(authentication);
        return reviews.recallHealth(user.id());
    }

    public record AnswerRequest(Integer selectedIndex, Boolean practice) {
    }
}
