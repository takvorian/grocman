package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import org.junit.jupiter.api.Test;

/** Password rules (Q-SEC-4 password part of the brief: length, BCrypt input limit, not the user name). */
class PasswordPolicyTest {

    private static final String FIELD = "password";

    @Test
    void validPassword_hasNoViolation() {
        assertThat(PasswordPolicy.check(FIELD, "12345678", "anna")).isEmpty();
        assertThat(PasswordPolicy.check(FIELD, "x".repeat(72), "anna")).isEmpty();
    }

    @Test // characters are code points: four emoji are four characters
    void tooShort_countsCodePoints() {
        assertThat(PasswordPolicy.check(FIELD, "1234567", "anna"))
                .containsExactly(new FieldViolation(FIELD, ErrorCodes.FIELD_PASSWORD_TOO_SHORT, 8));
        assertThat(codes("\uD83D\uDE00".repeat(7))).containsExactly(ErrorCodes.FIELD_PASSWORD_TOO_SHORT);
        assertThat(codes("\uD83D\uDE00".repeat(8))).isEmpty();
    }

    @Test // BCrypt reads 72 bytes: longer passwords are refused instead of silently truncated
    void tooLong_countsUtf8Bytes() {
        assertThat(PasswordPolicy.check(FIELD, "x".repeat(73), "anna"))
                .containsExactly(new FieldViolation(FIELD, ErrorCodes.FIELD_PASSWORD_TOO_LONG, 72));
        assertThat(codes("ä".repeat(36))).isEmpty();
        assertThat(codes("ä".repeat(37))).containsExactly(ErrorCodes.FIELD_PASSWORD_TOO_LONG);
        assertThat(PasswordPolicy.fitsHashInput("ä".repeat(36))).isTrue();
        assertThat(PasswordPolicy.fitsHashInput("ä".repeat(37))).isFalse();
    }

    @Test
    void userName_isRefusedIgnoringCase() {
        assertThat(PasswordPolicy.check(FIELD, "Annabelle", " annabelle"))
                .containsExactly(new FieldViolation(FIELD, ErrorCodes.FIELD_PASSWORD_EQUALS_USERNAME));
        assertThat(codes("abc")).containsExactly(ErrorCodes.FIELD_PASSWORD_TOO_SHORT);
    }

    private static java.util.List<String> codes(String password) {
        return PasswordPolicy.check(FIELD, password, "someone").stream().map(FieldViolation::code).toList();
    }
}
