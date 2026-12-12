package com.lodestar.auth;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MeController {

    private final UserService users;

    public MeController(UserService users) {
        this.users = users;
    }

    @GetMapping("/api/me")
    public MeResponse me(Authentication authentication) {
        return MeResponse.from(users.currentUser(authentication));
    }

    @DeleteMapping("/api/me")
    public ResponseEntity<Void> delete(Authentication authentication, HttpSession session) {
        User user = users.currentUser(authentication);
        users.delete(user.id());
        session.invalidate();
        return ResponseEntity.noContent().build();
    }
}
