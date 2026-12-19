package de.tiktak.grocman.i18n.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Q-I18N-3: If-None-Match uses the weak comparison and accepts lists and *. */
class EntityTagsTest {

    private static final String TAG = "\"abc\"";

    @Test
    void matches() {
        assertThat(EntityTags.matches(TAG, TAG)).isTrue();
        assertThat(EntityTags.matches("W/\"abc\"", TAG)).isTrue();
        assertThat(EntityTags.matches("\"x\", \"abc\"", TAG)).isTrue();
        assertThat(EntityTags.matches("*", TAG)).isTrue();
    }

    @Test
    void doesNotMatch() {
        assertThat(EntityTags.matches(null, TAG)).isFalse();
        assertThat(EntityTags.matches(" ", TAG)).isFalse();
        assertThat(EntityTags.matches("\"abd\"", TAG)).isFalse();
        assertThat(EntityTags.matches("abc", TAG)).isFalse();
    }
}
