package com.lodestar.auth;

import com.lodestar.ranking.InterestThemeRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class MeController {

    private final UserService users;
    private final InterestThemeRepository themes;

    public MeController(UserService users, InterestThemeRepository themes) {
        this.users = users;
        this.themes = themes;
    }

    @GetMapping("/api/me")
    public MeResponse me(Authentication authentication) {
        User user = users.currentUser(authentication);
        var data = themes.findThemes(user.id()).orElse(null);
        return MeResponse.from(
                user,
                data == null ? List.of() : data.liked(),
                data == null ? List.of() : data.disliked());
    }

    @DeleteMapping("/api/me")
    public ResponseEntity<Void> delete(Authentication authentication, HttpSession session) {
        User user = users.currentUser(authentication);
        users.delete(user.id());
        session.invalidate();
        return ResponseEntity.noContent().build();
    }
}
