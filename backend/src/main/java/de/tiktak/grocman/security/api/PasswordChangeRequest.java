package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.PasswordPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Body of {@code PUT /api/v1/me/password} (API-AUTH, W01.3). */
public record PasswordChangeRequest(@NotNull String currentPassword,
        @Schema(minLength = PasswordPolicy.MIN_LENGTH, maxLength = PasswordPolicy.MAX_BYTES,
                description = NEW_PASSWORD_RULES) @NotNull String newPassword) {

    /**
     * M1-B0 (2): the rules of a new password ({@link PasswordPolicy}) as the contract states them. {@code maxLength}
     * cannot express bytes: it is the upper bound in characters, which ASCII passwords reach exactly.
     */
    static final String NEW_PASSWORD_RULES = "At least " + PasswordPolicy.MIN_LENGTH + " characters and at most "
            + PasswordPolicy.MAX_BYTES + " bytes in UTF-8, so maxLength holds for ASCII only: a character outside "
            + "ASCII takes two to four bytes, and the server checks the bytes (PASSWORD_TOO_LONG). Not the user name "
            + "(PASSWORD_EQUALS_USERNAME).";

    /** Never prints the passwords (logs, exception messages). */
    @Override
    public String toString() {
        return "PasswordChangeRequest[currentPassword=***, newPassword=***]";
    }
}
