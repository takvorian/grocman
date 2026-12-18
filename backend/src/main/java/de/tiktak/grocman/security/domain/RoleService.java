package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.security.persistence.RoleRepository;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Roles (Q-SEC-5). The administration endpoints ({@code /roles}) follow in a later package. */
@Service
public class RoleService {

    private final RoleRepository roles;

    RoleService(RoleRepository roles) {
        this.roles = roles;
    }

    /** Field of the role name. */
    public static final String NAME_FIELD = "name";

    /**
     * Creates a role.
     *
     * @throws ValidationException 400 when the name is blank, longer than {@link Role#NAME_MAX_LENGTH} UTF-16
     *     characters or its comparison key longer than {@link UniqueNames#KEY_MAX_LENGTH}
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE} when another role has the same name ignoring case and
     *     accents
     */
    @Transactional
    public long createRole(String name, Set<Permission> permissions) {
        if (name.isBlank()) {
            throw new ValidationException(new FieldViolation(NAME_FIELD, ErrorCodes.FIELD_REQUIRED));
        }
        if (UniqueNames.displayName(name).length() > Role.NAME_MAX_LENGTH || !UniqueNames.keyFits(name)) {
            throw new ValidationException(new FieldViolation(NAME_FIELD, ErrorCodes.FIELD_NAME_TOO_LONG));
        }
        if (roles.existsByNormalizedName(UniqueNames.comparisonKey(name))) {
            throw new ConflictException(ErrorCodes.NAME_NOT_UNIQUE);
        }
        return roles.saveAndFlush(new Role(name, permissions)).getId();
    }

    /** Id of a shipped role. */
    @Transactional(readOnly = true)
    public long systemRoleId(SystemRole key) {
        return roles.findBySystemKey(key).orElseThrow(() -> new IllegalStateException("Missing shipped role " + key))
                .getId();
    }
}
