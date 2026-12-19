package de.tiktak.grocman.security.persistence;

/**
 * How many users hold a role.
 *
 * @param roleId the role
 * @param users number of users holding it
 */
public record RoleUsage(Long roleId, Long users) {
}
