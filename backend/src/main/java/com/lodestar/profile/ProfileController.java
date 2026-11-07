package com.lodestar.profile;

import com.lodestar.auth.MeResponse;
import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final UserService users;
    private final ProfileService profiles;

    public ProfileController(UserService users, ProfileService profiles) {
        this.users = users;
        this.profiles = profiles;
    }

    @PutMapping
    public MeResponse save(
            @Valid @RequestBody ProfileRequest request,
            Authentication authentication) {
        User user = users.currentUser(authentication);
        return MeResponse.from(profiles.save(user.id(), request.interestProfile()));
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
