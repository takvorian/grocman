package de.tiktak.grocman.common.api;

import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonSerialize;

/**
 * One property of a partial update ({@code PATCH}, API-C-3). The JSON body distinguishes three cases:
 * <ul>
 *   <li>property absent: {@link #absent()}, the value stays unchanged;</li>
 *   <li>property {@code null}: {@link #ofNull()}, the value is cleared; where it cannot be empty, the value type
 *       carries {@code @NotNull} and bean validation answers 400 ({@code NOT_NULL} on the field);</li>
 *   <li>a value: {@link #of(Object)}, the value is set; the constraints on the value type apply to it
 *       ({@code Patch<@Size(max = 100) String>}), and it is read with the strict JSON rules of its type.</li>
 * </ul>
 * Use it as record component of a {@code *Request}: {@code Patch<@NotNull @Size(max = 100) String> displayName}. The
 * OpenAPI description shows the value type; the property is never required, and it is nullable unless the value type
 * is {@code @NotNull}. Apply it with {@link #ifPresent}: {@code request.email().ifPresent(user::setEmail)}.
 *
 * @param <T> the value type
 */
@JsonDeserialize(using = PatchDeserializer.class)
@JsonSerialize(using = PatchSerializer.class)
public final class Patch<T> {

    private static final Patch<?> ABSENT = new Patch<>(false, null);
    private static final Patch<?> NULL = new Patch<>(true, null);

    private final boolean present;
    private final @Nullable T value;

    private Patch(boolean present, @Nullable T value) {
        this.present = present;
        this.value = value;
    }

    /** The property was not sent: leave the value unchanged. */
    @SuppressWarnings("unchecked")
    public static <T> Patch<T> absent() {
        return (Patch<T>) ABSENT;
    }

    /** The property was sent as {@code null}: clear the value. */
    @SuppressWarnings("unchecked")
    public static <T> Patch<T> ofNull() {
        return (Patch<T>) NULL;
    }

    /** The property was sent with this value: set it. */
    public static <T> Patch<T> of(T value) {
        return new Patch<>(true, Objects.requireNonNull(value, "value"));
    }

    /** {@link #of} for a value, {@link #ofNull()} for {@code null}. */
    public static <T> Patch<T> ofNullable(@Nullable T value) {
        return value == null ? ofNull() : of(value);
    }

    /** Whether the property was sent, with a value or as {@code null}. */
    public boolean isPresent() {
        return present;
    }

    /**
     * The value sent; {@code null} when the property was sent as {@code null}.
     *
     * @throws NoSuchElementException when the property was not sent
     */
    public @Nullable T value() {
        if (!present) {
            throw new NoSuchElementException("The property was not sent");
        }
        return value;
    }

    /** The value sent ({@code null} included), or {@code current} when the property was not sent. */
    public @Nullable T orElse(@Nullable T current) {
        return present ? value : current;
    }

    /** Calls {@code action} with the value sent ({@code null} included); does nothing when it was not sent. */
    public void ifPresent(Consumer<? super @Nullable T> action) {
        if (present) {
            action.accept(value);
        }
    }

    /** Converts a value; {@code null} and absence stay as they are. */
    public <R> Patch<R> map(Function<? super T, ? extends R> mapper) {
        if (!present) {
            return absent();
        }
        return value == null ? ofNull() : ofNullable(mapper.apply(value));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Patch<?> that && present == that.present && Objects.equals(value, that.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(present, value);
    }

    /** Never prints the value (it may be a secret, Q-NF-4). */
    @Override
    public String toString() {
        if (!present) {
            return "Patch.absent";
        }
        return value == null ? "Patch.null" : "Patch.value";
    }
}
