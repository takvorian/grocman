package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.security.domain.UserProfile;
import org.springframework.stereotype.Component;

/** Maps {@link UserProfile} to {@link MeResponse}; permissions in their declaration order. */
@Component
public class MeMapper {

    public MeResponse toResponse(UserProfile profile) {
        return new MeResponse(profile.id(), profile.username(), profile.displayName(), profile.email(),
                profile.language(), profile.roles().stream().map(role -> new Ref(role.id(), role.name())).toList(),
                profile.permissions().stream().sorted().toList(), profile.mustChangePassword());
    }
}
