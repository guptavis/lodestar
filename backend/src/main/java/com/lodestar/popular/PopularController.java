package com.lodestar.popular;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import com.lodestar.ranking.FeedbackRepository;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@RestController
public class PopularController {

    private final HackerNewsService service;
    private final UserService users;
    private final FeedbackRepository feedback;

    public PopularController(
            HackerNewsService service,
            UserService users,
            FeedbackRepository feedback) {
        this.service = service;
        this.users = users;
        this.feedback = feedback;
    }

    @GetMapping("/api/popular")
    public List<PopularItem> popular(Authentication authentication) {
        User user = users.currentUser(authentication);
        Set<Long> excluded = new HashSet<>(feedback.excludedArticleIds(user.id()));
        return service.popular().stream()
                .filter(item -> !excluded.contains(item.articleId()))
                .toList();
    }
}
