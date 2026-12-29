package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * What the user has left empty on purpose (D62, D66): such a field gets no proposal, while the others still get theirs.
 * A property that is merely absent cannot say so, because it asks for the proposal.
 */
public record EmptyFields(List<EmptyField> fields) {

    public static final EmptyFields NONE = new EmptyFields(List.of());
    private static final String PROPERTY = "leaveEmpty";

    /** @param fields as requested; {@code null}: none */
    public static EmptyFields of(@Nullable List<EmptyField> fields) {
        return fields == null ? NONE : new EmptyFields(List.copyOf(fields));
    }

    /**
     * A field a line can leave empty.
     *
     * @param value what was entered in it
     */
    record Entered(EmptyField field, @Nullable Object value) {
    }

    boolean has(EmptyField field) {
        return fields.contains(field);
    }

    /** What the user said about a field: absent asks for the proposal, {@code null} leaves it empty. */
    <T> Patch<T> entered(EmptyField field, @Nullable T value) {
        return value == null && !has(field) ? Patch.absent() : Patch.ofNullable(value);
    }

    /**
     * {@code NOT_APPLICABLE} on each field that cannot be left empty here, or was filled in as well.
     *
     * @param path what stands before the names of the fields, e.g. {@code lines[2].}
     */
    void check(String path, List<FieldViolation> violations, Entered... possible) {
        for (int index = 0; index < fields.size(); index++) {
            EmptyField field = fields.get(index);
            if (Stream.of(possible).noneMatch(next -> next.field() == field && next.value() == null)) {
                violations.add(new FieldViolation(path + FieldPaths.item(PROPERTY, index),
                        ErrorCodes.FIELD_NOT_APPLICABLE));
            }
        }
    }
}
