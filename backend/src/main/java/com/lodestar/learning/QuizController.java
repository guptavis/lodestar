package com.lodestar.learning;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class QuizController {

    private final UserService users;
    private final QuizService quizzes;

    public QuizController(UserService users, QuizService quizzes) {
        this.users = users;
        this.quizzes = quizzes;
    }

    @GetMapping("/api/items/{articleId}/quiz")
    public QuizService.QuizView get(@PathVariable long articleId, Authentication authentication) {
        User user = users.currentUser(authentication);
        return quizzes.getExisting(user.id(), articleId);
    }

    @PostMapping("/api/items/{articleId}/quiz")
    public QuizService.QuizView generate(@PathVariable long articleId, Authentication authentication) {
        User user = users.currentUser(authentication);
        return quizzes.getOrGenerate(user.id(), articleId);
    }
}
