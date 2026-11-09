package com.lodestar.feed;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/feeds")
public class FeedController {

    private final UserService users;
    private final FeedService feeds;

    public FeedController(UserService users, FeedService feeds) {
        this.users = users;
        this.feeds = feeds;
    }

    @GetMapping
    public List<FeedView> list(Authentication authentication) {
        return feeds.list(users.currentUser(authentication).id()).stream()
                .map(FeedView::from)
                .toList();
    }

    @PostMapping
    public ResponseEntity<FeedView> add(
            @Valid @RequestBody AddFeedRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        FeedService.AddResult result = feeds.add(user.id(), request.url());
        return ResponseEntity
                .status(result.createdSubscription() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(FeedView.from(result.feed()));
    }

    @DeleteMapping("/{feedId}/subscription")
    public ResponseEntity<Void> unsubscribe(
            @PathVariable long feedId,
            Authentication authentication) {
        feeds.unsubscribe(users.currentUser(authentication).id(), feedId);
        return ResponseEntity.noContent().build();
    }

    public record AddFeedRequest(
            @NotBlank(message = "url is required")
            @Size(max = 2048, message = "url is too long")
            String url) {
    }

    public record FeedView(
            long id,
            String feedUrl,
            String siteUrl,
            String title,
            String description,
            Instant lastPolledAt,
            String lastError,
            int consecutiveFailures,
            boolean failing) {

        static FeedView from(Feed feed) {
            return new FeedView(
                    feed.id(),
                    feed.feedUrl(),
                    feed.siteUrl(),
                    feed.title(),
                    feed.description(),
                    feed.lastPolledAt(),
                    feed.lastError(),
                    feed.consecutiveFailures(),
                    feed.failing());
        }
    }
}
