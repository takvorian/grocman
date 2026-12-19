package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.text.UniqueNames;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A user (W24.1, table {@code user_account}: {@code user} is a reserved word). Without password hash the user cannot
 * sign in with a password (technical user). Sign-in counters live in {@link LoginState}.
 */
@Entity
public class UserAccount extends BaseEntity {

    /** Longest display name. */
    public static final int DISPLAY_NAME_MAX_LENGTH = 100;
    /** Longest e-mail address (RFC 5321). */
    public static final int EMAIL_MAX_LENGTH = 254;
    /** Longest BCP-47 language tag stored. */
    public static final int LANGUAGE_MAX_LENGTH = 35;

    @Column(nullable = false, length = Usernames.MAX_LENGTH)
    private String username;

    @Column(nullable = false, unique = true, length = UniqueNames.KEY_MAX_LENGTH)
    private String normalizedUsername;

    @Column(nullable = false, length = DISPLAY_NAME_MAX_LENGTH)
    private String displayName;

    @Column(length = EMAIL_MAX_LENGTH)
    private String email;

    @Column(length = LANGUAGE_MAX_LENGTH)
    private String language;

    @Column(nullable = false)
    private boolean active;

    private String passwordHash;

    @Column(nullable = false)
    private boolean mustChangePassword;

    /** Web sessions are valid only while they carry this generation (W24.1); raising it ends all of them at once. */
    @Column(nullable = false)
    private int sessionGeneration;

    @ManyToMany
    @JoinTable(name = "user_account_role", joinColumns = @JoinColumn(name = "user_account_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();

    protected UserAccount() {
    }

    /** An active user without password. */
    public UserAccount(String username, String displayName, Set<Role> roles) {
        if (roles.isEmpty()) {
            throw new IllegalArgumentException("A user has at least one role");
        }
        this.username = Usernames.displayForm(username);
        this.normalizedUsername = Usernames.normalize(username);
        this.displayName = displayName;
        this.roles.addAll(roles);
        this.active = true;
    }

    public String getUsername() {
        return username;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public Optional<String> getEmail() {
        return Optional.ofNullable(email);
    }

    public void setEmail(@Nullable String email) {
        this.email = email;
    }

    public Optional<String> getLanguage() {
        return Optional.ofNullable(language);
    }

    public void setLanguage(@Nullable String language) {
        this.language = language;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Optional<String> getPasswordHash() {
        return Optional.ofNullable(passwordHash);
    }

    public int getSessionGeneration() {
        return sessionGeneration;
    }

    /** Ends every web session of the user at their next request (they carry an older generation). */
    public void endSessions() {
        sessionGeneration++;
    }

    /** Whether the user can sign in with a password; without one it is a technical user (W24.1). */
    public boolean hasPassword() {
        return passwordHash != null;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    /**
     * Sets a password (hash); {@code null} removes it (technical user without password sign-in). {@code mustChange}
     * forces a change at the next sign-in (W01.3).
     */
    public void setPassword(@Nullable String hash, boolean mustChange) {
        this.passwordHash = hash;
        this.mustChangePassword = mustChange;
    }

    /** Replaces the hash of the unchanged password by one in the current format (DelegatingPasswordEncoder). */
    void upgradePasswordHash(String hash) {
        this.passwordHash = hash;
    }

    /**
     * Replaces the roles (user administration).
     *
     * @throws IllegalArgumentException without any role: every user has at least one
     */
    public void setRoles(Set<Role> assigned) {
        if (assigned.isEmpty()) {
            throw new IllegalArgumentException("A user has at least one role");
        }
        roles.clear();
        roles.addAll(assigned);
    }

    public Set<Role> getRoles() {
        return Set.copyOf(roles);
    }

    /** Whether the user holds the shipped role {@code key}. */
    public boolean holdsRole(SystemRole key) {
        return roles.stream().anyMatch(role -> role.getSystemKey().filter(key::equals).isPresent());
    }

    /**
     * W24.4: an administrator who can rescue the installation: active, able to sign in with a password and holding
     * the administrator role. A technical user without password does not count, nor does a role that merely grants
     * {@link Permission#USER_ADMIN}.
     */
    public boolean isSignInAdministrator() {
        return active && hasPassword() && holdsRole(SystemRole.ADMINISTRATOR);
    }

    /** Union of the effective permissions of all roles. */
    public Set<Permission> effectivePermissions() {
        Set<Permission> permissions = EnumSet.noneOf(Permission.class);
        roles.forEach(role -> permissions.addAll(role.effectivePermissions()));
        return permissions;
    }
}
