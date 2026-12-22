package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.security.persistence.RoleUsage;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Roles (Q-SEC-5, Q-SEC-6, W24.3, API-AUTH {@code /roles}).
 *
 * <ul>
 *   <li>The administrator role always has every permission and cannot be changed or deleted.</li>
 *   <li>The other shipped roles can be renamed and get other permissions, but not be deleted: they are found by their
 *       {@link SystemRole} key and would be created again at the next start.</li>
 *   <li>A role still held by users cannot be deleted; a role may have no permissions.</li>
 *   <li>Changed permissions take effect with the next request of every user holding the role: permissions are read
 *       for every request, with a web session and with an access token.</li>
 * </ul>
 */
@Service
public class RoleService {

    /** Field of the role name. */
    public static final String NAME_FIELD = "name";

    /** Unique constraint of {@code role.normalized_name} (Liquibase). */
    static final String NAME_CONSTRAINT = "uk_role_normalized_name";

    private final RoleRepository roles;

    RoleService(RoleRepository roles) {
        this.roles = roles;
    }

    /**
     * Creates a role.
     *
     * @throws ValidationException 400 when the name breaks {@link UniqueNames#requireValidName} (at most
     *     {@link Role#NAME_MAX_LENGTH} characters)
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE} when another role has the same name ignoring case and
     *     accents
     */
    @Transactional
    public long createRole(String name, Set<Permission> permissions) {
        UniqueNames.requireValidName(NAME_FIELD, name, Role.NAME_MAX_LENGTH);
        if (roles.existsByNormalizedName(UniqueNames.comparisonKey(name))) {
            throw nameNotUnique();
        }
        return saveAndFlush(new Role(name, permissions)).getId();
    }

    /** Id of a shipped role. */
    @Transactional(readOnly = true)
    public long systemRoleId(SystemRole key) {
        return roles.findBySystemKey(key).orElseThrow(() -> new IllegalStateException("Missing shipped role " + key))
                .getId();
    }

    /** One page of roles with their permissions and number of users, in a fixed number of queries. */
    @Transactional(readOnly = true)
    public Page<RoleDetails> list(Pageable pageable) {
        Page<Role> page = roles.findAll(pageable);
        List<Long> ids = page.map(Role::getId).toList();
        if (ids.isEmpty()) {
            return page.map(role -> RoleDetails.of(role, 0));
        }
        roles.findWithPermissionsByIdIn(ids); // initialises the permissions of the page's roles in one query
        Map<Long, Long> userCounts = roles.countUsersByRoleIdIn(ids).stream()
                .collect(Collectors.toMap(RoleUsage::roleId, RoleUsage::users));
        return page.map(role -> RoleDetails.of(role, userCounts.getOrDefault(role.getId(), 0L)));
    }

    /** @throws NotFoundException 404 when the role does not exist */
    @Transactional(readOnly = true)
    public RoleDetails get(long roleId) {
        return details(find(roleId));
    }

    /**
     * Changes name and permissions of a role (W24.3).
     *
     * @throws BusinessRuleException 422 {@code ROLE_NOT_EDITABLE} for the administrator role
     * @throws ValidationException 400 for an invalid name (the API rejects a cleared one)
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE} or {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public RoleDetails update(long roleId, long requestedVersion, RoleChanges changes) {
        Role role = find(roleId);
        OptimisticLocking.verify(requestedVersion, role);
        if (!role.isEditable()) {
            throw new BusinessRuleException(ErrorCodes.ROLE_NOT_EDITABLE);
        }
        changes.name().ifPresent(name -> rename(role, Objects.requireNonNull(name, "A role name cannot be cleared")));
        changes.permissions().ifPresent(permissions -> role.setPermissions(
                Objects.requireNonNullElseGet(permissions, () -> EnumSet.noneOf(Permission.class))));
        return details(saveAndFlush(role));
    }

    /**
     * Deletes a role created by users (W24.3).
     *
     * @throws BusinessRuleException 422 {@code ROLE_NOT_DELETABLE} for a shipped role
     * @throws ConflictException 409 {@code ROLE_IN_USE} (argument: number of users) or {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public void delete(long roleId, long requestedVersion) {
        Role role = find(roleId);
        OptimisticLocking.verify(requestedVersion, role);
        if (!role.isDeletable()) {
            throw new BusinessRuleException(ErrorCodes.ROLE_NOT_DELETABLE);
        }
        long users = userCount(roleId);
        if (users > 0) {
            throw new ConflictException(ErrorCodes.ROLE_IN_USE, users);
        }
        roles.delete(role);
        roles.flush();
    }

    /** Saves; a name that only the database's unique constraint catches gets the error of the check before it. */
    private Role saveAndFlush(Role role) {
        return UniqueViolations.translate(() -> roles.saveAndFlush(role), NAME_CONSTRAINT, RoleService::nameNotUnique);
    }

    private static ConflictException nameNotUnique() {
        return ConflictException.onField(NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE);
    }

    private void rename(Role role, String name) {
        UniqueNames.requireValidName(NAME_FIELD, name, Role.NAME_MAX_LENGTH);
        boolean taken = roles.findByNormalizedName(UniqueNames.comparisonKey(name))
                .filter(other -> !other.getId().equals(role.getId())).isPresent();
        if (taken) {
            throw nameNotUnique();
        }
        role.rename(name);
    }

    private long userCount(long roleId) {
        return roles.countUsersByRoleIdIn(List.of(roleId)).stream().mapToLong(RoleUsage::users).sum();
    }

    private RoleDetails details(Role role) {
        return RoleDetails.of(role, userCount(role.getId()));
    }

    private Role find(long roleId) {
        return roles.findById(roleId).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }
}
