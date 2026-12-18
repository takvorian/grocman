package de.tiktak.grocman.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.testsupport.TestItem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

/** API-C-6 / Q-NF-2: version from body or If-Match; mismatch is 409, missing version 400. */
class OptimisticLockingTest {

    @Test
    void bodyVersion_isUsedWithoutHeader() {
        assertThat(OptimisticLocking.requestedVersion(4L, null)).isEqualTo(4L);
        assertThat(OptimisticLocking.requestedVersion(4L, " ")).isEqualTo(4L);
    }

    @Test
    void bodyAndHeader_mustAgree() {
        assertThat(OptimisticLocking.requestedVersion(4L, "\"4\"")).isEqualTo(4L);
        assertViolation(4L, "\"9\"", ErrorCodes.FIELD_INVALID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"3", "\"3\"", " 3 "})
    void ifMatchHeader_isParsed(String header) {
        assertThat(OptimisticLocking.requestedVersion(null, header)).isEqualTo(3L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void missingVersion_isRequiredField(String header) {
        assertViolation(null, header, ErrorCodes.FIELD_REQUIRED);
        assertViolation(null, null, ErrorCodes.FIELD_REQUIRED);
    }

    @ParameterizedTest // F1/H1: overflow, weak tags, unbalanced quotes, lists and wildcards are not a version
    @ValueSource(strings = {"*", "99999999999999999999", "\"99999999999999999999\"", "W/\"3\"", "\"3", "3\"",
        "-1", "\"3\", \"4\""})
    void malformedIfMatch_isInvalidField(String header) {
        assertViolation(null, header, ErrorCodes.FIELD_INVALID);
    }

    @Test
    void verify_acceptsCurrentAndRejectsStaleVersion() {
        TestItem item = new TestItem("name", null, null, null);
        ReflectionTestUtils.setField(item, "version", 2L);

        assertThatNoException().isThrownBy(() -> OptimisticLocking.verify(2L, item));
        assertThatThrownBy(() -> OptimisticLocking.verify(1L, item))
                .isInstanceOfSatisfying(ConflictException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION);
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                });
    }

    @Test
    void verify_rejectsUnsavedEntity() {
        assertThatThrownBy(() -> OptimisticLocking.verify(0L, new TestItem("name", null, null, null)))
                .isInstanceOf(ConflictException.class);
    }

    private static void assertViolation(Long bodyVersion, String header, String code) {
        assertThatThrownBy(() -> OptimisticLocking.requestedVersion(bodyVersion, header))
                .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getViolations())
                        .containsExactly(new FieldViolation(OptimisticLocking.VERSION_FIELD, code)));
    }
}
