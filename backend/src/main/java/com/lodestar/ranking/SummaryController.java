package com.lodestar.ranking;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SummaryController {

    private final UserService users;
    private final SummarizeService summaries;

    public SummaryController(UserService users, SummarizeService summaries) {
        this.users = users;
        this.summaries = summaries;
    }

    @PostMapping("/api/items/{articleId}/summary")
    public SummaryResponse summarize(@PathVariable long articleId, Authentication authentication) {
        User user = users.currentUser(authentication);
        String summary = summaries.summarize(user.id(), articleId);
        return new SummaryResponse(articleId, summary);
    }

    public record SummaryResponse(long articleId, String summary) {
    }
}
