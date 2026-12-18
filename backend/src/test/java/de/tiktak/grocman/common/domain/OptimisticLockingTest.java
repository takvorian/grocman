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
    void bodyVersion_winsOverHeader() {
        assertThat(OptimisticLocking.requestedVersion(4L, "\"9\"")).isEqualTo(4L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"3", "\"3\"", "W/\"3\"", " 3 "})
    void ifMatchHeader_isParsed(String header) {
        assertThat(OptimisticLocking.requestedVersion(null, header)).isEqualTo(3L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void missingVersion_isRequiredField(String header) {
        assertViolation(header, ErrorCodes.FIELD_REQUIRED);
        assertViolation(null, ErrorCodes.FIELD_REQUIRED);
    }

    @Test
    void malformedIfMatch_isInvalidField() {
        assertViolation("*", ErrorCodes.FIELD_INVALID);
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

    private static void assertViolation(String header, String code) {
        assertThatThrownBy(() -> OptimisticLocking.requestedVersion(null, header))
                .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getViolations())
                        .containsExactly(new FieldViolation(OptimisticLocking.VERSION_FIELD, code)));
    }
}
