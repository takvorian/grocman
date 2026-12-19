package de.tiktak.grocman.security.persistence;

import de.tiktak.grocman.security.domain.UserAccount;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A user of the user list with the last sign-in.
 *
 * @param lastLoginAt last successful sign-in; {@code null} when the user never signed in
 */
public record UserAccountRow(UserAccount user, @Nullable Instant lastLoginAt) {
}
