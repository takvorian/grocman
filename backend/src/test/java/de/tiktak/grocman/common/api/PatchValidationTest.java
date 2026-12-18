package de.tiktak.grocman.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Bean validation of the value of a {@link Patch} (API-C-3), with the extractor found through the service loader. */
class PatchValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    record Change(Patch<@NotNull @Size(max = 3) String> required, Patch<@Size(max = 3) String> optional,
            @Size(max = 3) Patch<String> onComponent) {
    }

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @Test // API-C-3: an absent property is not validated
    void absent_isNotValidated() {
        assertThat(validator.validate(new Change(Patch.absent(), Patch.absent(), Patch.absent()))).isEmpty();
    }

    @Test // API-C-3: null clears an optional value and is rejected where the value type is @NotNull
    void null_isRejectedOnlyWhereTheValueIsRequired() {
        Set<ConstraintViolation<Change>> violations = validator.validate(
                new Change(Patch.ofNull(), Patch.ofNull(), Patch.ofNull()));

        assertThat(violations).singleElement().satisfies(violation -> {
            assertThat(violation.getPropertyPath()).hasToString("required");
            assertThat(violation.getConstraintDescriptor().getAnnotation()).isInstanceOf(NotNull.class);
        });
    }

    @Test // API-C-3: the constraints of the value type apply to a value, also when written on the component
    void value_isValidated() {
        Set<ConstraintViolation<Change>> violations = validator.validate(
                new Change(Patch.of("long"), Patch.of("long"), Patch.of("long")));

        assertThat(violations).extracting(violation -> violation.getPropertyPath().iterator().next().getName())
                .containsExactlyInAnyOrder("required", "optional", "onComponent");
        assertThat(validator.validate(new Change(Patch.of("ok"), Patch.of("ok"), Patch.of("ok")))).isEmpty();
    }
}
