package com.lodestar.ranking;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@RestController
public class SummaryController {

    private final UserService users;
    private final SummarizeService summaries;
    private final ObjectMapper objectMapper;

    public SummaryController(UserService users, SummarizeService summaries, ObjectMapper objectMapper) {
        this.users = users;
        this.summaries = summaries;
        this.objectMapper = objectMapper;
    }

    @PostMapping(value = "/api/items/{articleId}/summary", produces = "application/x-ndjson")
    public StreamingResponseBody summarize(@PathVariable long articleId, Authentication authentication) {
        User user = users.currentUser(authentication);
        SummarizeService.SummaryStream result = summaries.stream(user.id(), articleId);
        return StreamingResponses.ndjson(result.chunks(), result.persist(), objectMapper);
    }
}
