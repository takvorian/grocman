package de.tiktak.grocman.security.domain;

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

    /** Creates a role; the name must be unique (409 {@code CONSTRAINT_VIOLATION} otherwise). */
    @Transactional
    public long createRole(String name, Set<Permission> permissions) {
        return roles.saveAndFlush(new Role(name, permissions)).getId();
    }

    /** Id of a shipped role. */
    @Transactional(readOnly = true)
    public long systemRoleId(SystemRole key) {
        return roles.findBySystemKey(key).orElseThrow(() -> new IllegalStateException("Missing shipped role " + key))
                .getId();
    }
}
