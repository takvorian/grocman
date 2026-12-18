package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Rules for new passwords: at least {@value #MIN_LENGTH} characters, at most {@value #MAX_BYTES} bytes in UTF-8
 * (BCrypt ignores everything after that, so longer passwords are rejected instead of silently truncated), not equal to
 * the user name (ignoring case).
 */
public final class PasswordPolicy {

    /** Fewest characters (code points) of a password. */
    public static final int MIN_LENGTH = 8;
    /** Most bytes of a password in UTF-8: the input limit of BCrypt. */
    public static final int MAX_BYTES = 72;

    private PasswordPolicy() {
    }

    /** The rule violations of {@code password} for the user {@code username}, reported on {@code field}. */
    public static List<FieldViolation> check(String field, String password, String username) {
        List<FieldViolation> violations = new ArrayList<>();
        if (password.codePointCount(0, password.length()) < MIN_LENGTH) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_PASSWORD_TOO_SHORT, MIN_LENGTH));
        }
        if (!fitsHashInput(password)) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_PASSWORD_TOO_LONG, MAX_BYTES));
        }
        if (Usernames.normalize(password).equals(Usernames.normalize(username))) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_PASSWORD_EQUALS_USERNAME));
        }
        return violations;
    }

    /** Whether the password is within the {@value #MAX_BYTES} bytes BCrypt reads. */
    public static boolean fitsHashInput(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
    }
}
