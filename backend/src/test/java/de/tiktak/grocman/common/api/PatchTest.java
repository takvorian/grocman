package de.tiktak.grocman.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The PATCH building block (API-C-3): absent, null and value, read by a plain Jackson 3 mapper. */
class PatchTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    record Change(Patch<String> name, Patch<Integer> count, Patch<LocalDate> day, Patch<List<String>> tags) {
    }

    @Test // API-C-3: Jackson 3 hands an absent record component to getAbsentValue, not to getNullValue
    void absentProperty_isAbsent() {
        Change change = JSON.readValue("{}", Change.class);

        assertThat(change.name()).isEqualTo(Patch.absent());
        assertThat(change.count().isPresent()).isFalse();
        assertThat(change.day()).isSameAs(Patch.absent());
        assertThat(change.tags()).isSameAs(Patch.absent());
    }

    @Test // API-C-3: explicit null is "clear", distinct from absent
    void explicitNull_isNull() {
        Change change = JSON.readValue("{\"name\":null,\"count\":null,\"day\":null,\"tags\":null}", Change.class);

        assertThat(change.name()).isEqualTo(Patch.ofNull());
        assertThat(change.name().isPresent()).isTrue();
        assertThat(change.name().value()).isNull();
        assertThat(change.count()).isSameAs(Patch.ofNull());
        assertThat(change.day()).isSameAs(Patch.ofNull());
        assertThat(change.tags()).isSameAs(Patch.ofNull());
    }

    @Test // API-C-3: a value is read with the deserializer of the value type
    void value_isReadWithTheValueType() {
        Change change = JSON.readValue(
                "{\"name\":\"Anna\",\"count\":3,\"day\":\"2026-12-18\",\"tags\":[\"a\",\"b\"]}", Change.class);

        assertThat(change.name()).isEqualTo(Patch.of("Anna"));
        assertThat(change.count().value()).isEqualTo(3);
        assertThat(change.day().value()).isEqualTo(LocalDate.of(2026, 12, 18));
        assertThat(change.tags().value()).containsExactly("a", "b");
    }

    @Test
    void value_ofAbsent_throws() {
        assertThatThrownBy(() -> Patch.absent().value()).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> Patch.of(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void orElse_keepsTheCurrentValueOnlyWhenAbsent() {
        assertThat(Patch.<String>absent().orElse("current")).isEqualTo("current");
        assertThat(Patch.<String>ofNull().orElse("current")).isNull();
        assertThat(Patch.of("new").orElse("current")).isEqualTo("new");
        assertThat(Patch.ofNullable(null)).isSameAs(Patch.ofNull());
        assertThat(Patch.ofNullable("x")).isEqualTo(Patch.of("x"));
    }

    @Test
    void ifPresent_callsTheActionForNullAndValue() {
        List<@Nullable String> applied = new ArrayList<>();

        Patch.<String>absent().ifPresent(applied::add);
        Patch.<String>ofNull().ifPresent(applied::add);
        Patch.of("x").ifPresent(applied::add);

        assertThat(applied).containsExactly(null, "x");
    }

    @Test
    void map_convertsOnlyValues() {
        assertThat(Patch.<String>absent().map(String::length)).isSameAs(Patch.absent());
        assertThat(Patch.<String>ofNull().map(String::length)).isSameAs(Patch.ofNull());
        assertThat(Patch.of("abc").map(String::length)).isEqualTo(Patch.of(3));
        assertThat(Patch.of("abc").map(text -> null)).isSameAs(Patch.ofNull());
    }

    @Test // Q-NF-4: the value never appears in logs
    void toString_neverPrintsTheValue() {
        assertThat(Patch.absent()).hasToString("Patch.absent");
        assertThat(Patch.ofNull()).hasToString("Patch.null");
        assertThat(Patch.of("secret")).hasToString("Patch.value");
    }

    @Test
    void equality_followsStateAndValue() {
        assertThat(Patch.of("a")).isEqualTo(Patch.of("a")).hasSameHashCodeAs(Patch.of("a"))
                .isNotEqualTo(Patch.of("b")).isNotEqualTo(Patch.ofNull()).isNotEqualTo("a");
        assertThat(Patch.absent()).isNotEqualTo(Patch.ofNull());
    }

    @Test // FM-BK-6: a repeated request is recognised by its JSON, so every difference has to show
    void writing_tellsAbsentNullAndValueApart() {
        Change change = new Change(Patch.of("Anna"), Patch.ofNull(), Patch.absent(), Patch.of(List.of("a", "b")));

        assertThat(JSON.readTree(JSON.writeValueAsString(change))).isEqualTo(JSON.readTree(
                "{\"name\":[\"Anna\"],\"count\":[null],\"day\":[],\"tags\":[[\"a\",\"b\"]]}"));
    }

    @Test
    void uncontextualisedDeserializer_refusesToRead() {
        assertThatThrownBy(() -> new PatchDeserializer().deserialize(null, null))
                .isInstanceOf(IllegalStateException.class);
    }
}
