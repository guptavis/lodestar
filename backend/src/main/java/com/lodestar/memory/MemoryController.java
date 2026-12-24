package com.lodestar.memory;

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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/memory")
public class MemoryController {

    private final UserService users;
    private final MemoryService memories;

    public MemoryController(UserService users, MemoryService memories) {
        this.users = users;
        this.memories = memories;
    }

    @GetMapping
    public MemoryService.MemoryView view(Authentication authentication) {
        User user = users.currentUser(authentication);
        return memories.view(user.id());
    }

    @PutMapping("/settings")
    public MemorySettings updateSettings(
            @RequestBody MemorySettings settings,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        return memories.updateSettings(user.id(), settings);
    }

    @PostMapping("/items")
    public ResponseEntity<MemoryService.MemoryItemView> addItem(
            @Valid @RequestBody ItemRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        MemoryService.MemoryItemView item = memories.addItem(
                user.id(), request.category(), request.content());
        return ResponseEntity.status(HttpStatus.CREATED).body(item);
    }

    @PatchMapping("/items/{itemId}")
    public MemoryService.MemoryItemView updateItem(
            @PathVariable long itemId,
            @Valid @RequestBody UpdateItemRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        return memories.updateItem(user.id(), itemId, request.category(), request.content());
    }

    @DeleteMapping("/items/{itemId}")
    public ResponseEntity<Void> deleteItem(
            @PathVariable long itemId,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        memories.deleteItem(user.id(), itemId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/items")
    public ResponseEntity<Void> clear(Authentication authentication) {
        User user = users.currentUser(authentication);
        memories.clear(user.id());
        return ResponseEntity.noContent().build();
    }

    public record ItemRequest(
            @NotBlank(message = "category is required")
            String category,
            @NotBlank(message = "content is required")
            @Size(max = 500, message = "content must be 500 characters or fewer")
            String content
    ) {
    }

    public record UpdateItemRequest(
            String category,
            @Size(max = 500, message = "content must be 500 characters or fewer")
            String content
    ) {
    }
}
