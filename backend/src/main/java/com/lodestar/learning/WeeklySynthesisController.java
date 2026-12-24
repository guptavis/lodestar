package com.lodestar.learning;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class WeeklySynthesisController {

    private final UserService users;
    private final WeeklySynthesisService weekly;

    public WeeklySynthesisController(UserService users, WeeklySynthesisService weekly) {
        this.users = users;
        this.weekly = weekly;
    }

    @GetMapping("/api/learning/weekly")
    public WeeklySynthesisService.WeeklyView get(Authentication authentication) {
        User user = users.currentUser(authentication);
        return weekly.view(user.id());
    }

    @PostMapping("/api/learning/weekly")
    public WeeklySynthesisService.WeeklyView generate(Authentication authentication) {
        User user = users.currentUser(authentication);
        return weekly.generate(user.id());
    }
}
