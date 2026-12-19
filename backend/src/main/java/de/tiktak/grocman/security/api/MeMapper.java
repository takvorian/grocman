package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.security.domain.ProfileChanges;
import de.tiktak.grocman.security.domain.UserProfile;
import org.springframework.stereotype.Component;

/** Maps {@link UserProfile} to {@link MeResponse}, permissions in their declaration order, and profile changes. */
@Component
public class MeMapper {

    public MeResponse toResponse(UserProfile profile) {
        return new MeResponse(profile.id(), profile.version(), profile.username(), profile.displayName(),
                profile.email(), profile.language(),
                profile.roles().stream().map(role -> new Ref(role.id(), role.name())).toList(),
                profile.permissions().stream().sorted().toList(), profile.mustChangePassword());
    }

    public ProfileChanges toChanges(ProfileUpdateRequest request) {
        return new ProfileChanges(request.displayName(), request.email(), request.language());
    }
}
