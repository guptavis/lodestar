package com.lodestar.profile;

import com.lodestar.auth.MeResponse;
import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import com.lodestar.ranking.InterestThemeRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final UserService users;
    private final ProfileService profiles;
    private final InterestThemeRepository themes;

    public ProfileController(UserService users, ProfileService profiles, InterestThemeRepository themes) {
        this.users = users;
        this.profiles = profiles;
        this.themes = themes;
    }

    @PutMapping
    public MeResponse save(
            @Valid @RequestBody ProfileRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        User saved = profiles.save(user.id(), request.interestProfile());
        var data = themes.findThemes(saved.id()).orElse(null);
        return MeResponse.from(
                saved,
                data == null ? List.of() : data.liked(),
                data == null ? List.of() : data.disliked());
    }

    @DeleteMapping("/themes")
    public ResponseEntity<Void> clearLearnedThemes(Authentication authentication) {
        User user = users.currentUser(authentication);
        profiles.clearLearnedThemes(user.id());
        return ResponseEntity.noContent().build();
    }

    public record ProfileRequest(
            @NotBlank(message = "interestProfile is required")
            @Size(min = 10, max = 2000,
                    message = "interestProfile must be between 10 and 2000 characters")
            String interestProfile) {

        public ProfileRequest {
            interestProfile = interestProfile == null ? null : interestProfile.trim();
        }
    }
}
