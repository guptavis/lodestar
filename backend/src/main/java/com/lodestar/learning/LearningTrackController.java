package com.lodestar.learning;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/tracks")
public class LearningTrackController {

    private final UserService users;
    private final LearningTrackService tracks;

    public LearningTrackController(UserService users, LearningTrackService tracks) {
        this.users = users;
        this.tracks = tracks;
    }

    @GetMapping
    public List<LearningTrackService.TrackSummary> list(Authentication authentication) {
        User user = users.currentUser(authentication);
        return tracks.list(user.id());
    }

    @PostMapping
    public ResponseEntity<LearningTrackService.TrackDetail> create(
            @Valid @RequestBody TrackRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(tracks.create(user.id(), request.title(), request.goal()));
    }

    @GetMapping("/{trackId}")
    public LearningTrackService.TrackDetail get(
            @PathVariable long trackId,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        return tracks.get(user.id(), trackId);
    }

    @PutMapping("/{trackId}")
    public LearningTrackService.TrackDetail update(
            @PathVariable long trackId,
            @Valid @RequestBody TrackRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        return tracks.update(user.id(), trackId, request.title(), request.goal());
    }

    @DeleteMapping("/{trackId}")
    public ResponseEntity<Void> delete(
            @PathVariable long trackId,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        tracks.delete(user.id(), trackId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{trackId}/items")
    public ResponseEntity<LearningTrackService.TrackItemView> addItem(
            @PathVariable long trackId,
            @Valid @RequestBody AddItemRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(tracks.addItem(user.id(), trackId, request.articleId()));
    }

    @PatchMapping("/{trackId}/items/{itemId}")
    public LearningTrackService.TrackItemView setItemCompleted(
            @PathVariable long trackId,
            @PathVariable long itemId,
            @Valid @RequestBody ItemCompletionRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        return tracks.setItemCompleted(
                user.id(), trackId, itemId, request.completed());
    }

    @DeleteMapping("/{trackId}/items/{itemId}")
    public ResponseEntity<Void> removeItem(
            @PathVariable long trackId,
            @PathVariable long itemId,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        tracks.removeItem(user.id(), trackId, itemId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{trackId}/suggestions")
    public List<LearningTrackService.TrackSuggestion> suggestions(
            @PathVariable long trackId,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        return tracks.suggestions(user, trackId);
    }

    public record TrackRequest(
            @NotBlank(message = "title is required")
            @Size(max = 120, message = "title must be at most 120 characters")
            String title,
            @Size(max = 500, message = "goal must be at most 500 characters")
            String goal) {

        public TrackRequest {
            title = title == null ? null : title.trim();
            goal = goal == null || goal.isBlank() ? null : goal.trim();
        }
    }

    public record AddItemRequest(
            @NotNull(message = "articleId is required")
            @Positive(message = "articleId must be positive")
            Long articleId) {
    }

    public record ItemCompletionRequest(
            @NotNull(message = "completed is required")
            Boolean completed) {
    }
}
