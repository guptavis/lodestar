package com.lodestar.discovery;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/discovery")
public class DiscoveryController {

    private final UserService users;
    private final DiscoveryService discovery;

    public DiscoveryController(UserService users, DiscoveryService discovery) {
        this.users = users;
        this.discovery = discovery;
    }

    @PostMapping
    public List<DiscoveryCandidate> discover(Authentication authentication) {
        User user = users.currentUser(authentication);
        return discovery.discover(user.id());
    }
}
