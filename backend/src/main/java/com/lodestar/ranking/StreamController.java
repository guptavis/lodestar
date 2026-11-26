package com.lodestar.ranking;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import com.lodestar.common.ApiException;
import com.lodestar.config.AppProperties;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@RestController
public class StreamController {

    private final UserService users;
    private final ScoreRepository scores;
    private final AppProperties properties;

    public StreamController(UserService users, ScoreRepository scores, AppProperties properties) {
        this.users = users;
        this.scores = scores;
        this.properties = properties;
    }

    @GetMapping("/api/items")
    public StreamResponse items(
            @RequestParam(required = false) Integer minScore,
            @RequestParam(required = false) Long feedId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {
        if (page < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "page must be zero or greater");
        }
        if (size < 1 || size > 50) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "size must be between 1 and 50");
        }
        int threshold = minScore == null ? properties.scoreThreshold() : minScore;
        if (threshold < 0 || threshold > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "minScore must be between 0 and 100");
        }
        User user = users.currentUser(authentication);
        List<ScoredItem> rows = new ArrayList<>(scores.findItems(
                user.id(),
                user.profileVersion(),
                threshold,
                feedId,
                since,
                page * size,
                size + 1));
        boolean hasMore = rows.size() > size;
        if (hasMore) {
            rows = rows.subList(0, size);
        }
        return new StreamResponse(rows, page, size, hasMore);
    }

    public record StreamResponse(
            List<ScoredItem> items,
            int page,
            int size,
            boolean hasMore) {
    }
}
