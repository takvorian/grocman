package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import org.junit.jupiter.api.Test;

/** Q-I18N-2, W25.2: how a text follows the shipped default, and its status. */
class UiTextTest {

    private final Language german = new Language("de", "Deutsch", true);

    @Test
    void unmodifiedText_followsAChangedDefault() {
        UiText text = UiText.shipped("web.a.b", german, "alt");
        assertThat(text.followShippedDefault("alt")).isEqualTo(UiText.SyncOutcome.UNCHANGED);
        assertThat(text.followShippedDefault("neu")).isEqualTo(UiText.SyncOutcome.UPDATED);
        assertThat(text.getContent()).isEqualTo("neu");
        assertThat(text.isModified()).isFalse();
    }

    @Test
    void modifiedText_isKept_andRemembersTheNewDefault() {
        UiText text = UiText.shipped("web.a.b", german, "alt");
        text.enter("eigen");
        assertThat(text.isModified()).isTrue();
        assertThat(text.followShippedDefault("eigen")).isEqualTo(UiText.SyncOutcome.UPDATED);
        assertThat(text.isModified()).as("equal to the new default").isFalse();
        text.enter("wieder eigen");
        assertThat(text.followShippedDefault("neu")).isEqualTo(UiText.SyncOutcome.UPDATED);
        assertThat(text.getContent()).isEqualTo("wieder eigen");
        assertThat(text.getDefaultContent()).isEqualTo("neu");
        assertThat(text.followShippedDefault("neu")).isEqualTo(UiText.SyncOutcome.UNCHANGED);
    }

    @Test
    void defaultNoLongerShipped_unmodifiedIsObsolete_modifiedLosesItsDefault() {
        assertThat(UiText.shipped("web.a.b", german, "alt").followShippedDefault(null))
                .isEqualTo(UiText.SyncOutcome.OBSOLETE);
        UiText modified = UiText.shipped("web.a.b", german, "alt");
        modified.enter("eigen");
        assertThat(modified.followShippedDefault(null)).isEqualTo(UiText.SyncOutcome.UPDATED);
        assertThat(modified.hasDefault()).isFalse();
        assertThat(modified.isModified()).isTrue();
    }

    @Test
    void enteredText_equalToTheDefault_isUnmodified_andResetGoesBack() {
        UiText text = UiText.shipped("web.a.b", german, "alt");
        text.enter("alt");
        assertThat(text.isModified()).isFalse();
        text.enter("eigen");
        text.resetToDefault();
        assertThat(text.getContent()).isEqualTo("alt");
        assertThat(text.isModified()).isFalse();
    }

    @Test
    void textWithoutDefault_isModified_andCannotBeReset() {
        UiText text = UiText.entered("web.a.b", german, "eigen");
        assertThat(text.isModified()).isTrue();
        assertThat(text.hasDefault()).isFalse();
        assertThatIllegalStateException().isThrownBy(text::resetToDefault);
    }
}
