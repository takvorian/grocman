package de.tiktak.grocman.security.api;

import jakarta.validation.constraints.NotNull;

/** Body of {@code PUT /api/v1/me/password} (API-AUTH, W01.3). */
public record PasswordChangeRequest(@NotNull String currentPassword, @NotNull String newPassword) {

    /** Never prints the passwords (logs, exception messages). */
    @Override
    public String toString() {
        return "PasswordChangeRequest[currentPassword=***, newPassword=***]";
    }
}
