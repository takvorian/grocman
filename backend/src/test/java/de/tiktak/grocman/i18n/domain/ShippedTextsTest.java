package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** Q-I18N-2, D1: all module files of all languages are read, as UTF-8. */
class ShippedTextsTest {

    @Test
    void fromClasspath_readsEveryModuleFile() {
        ShippedTexts shipped = ShippedTexts.fromClasspath();
        assertThat(shipped.languages()).contains("en", "de");
        assertThat(shipped.text("de", "server.error.CONSTRAINT_VIOLATION")).hasValueSatisfying(
                text -> assertThat(text).contains("Änderung"));
        assertThat(shipped.text("en", "server.error.LANGUAGE_NOT_FOUND")).isPresent();
        assertThat(shipped.text("de", "web.i18nTest.chill")).contains("Kühlen ab");
        assertThat(shipped.keys()).contains("common.enum.Permission.STOCK_READ", "web.login.testTitle");
        assertThat(shipped.size()).isGreaterThanOrEqualTo(2 * shipped.textsByLanguage().get("en").size());
    }

    @Test
    void textsAreCopied() {
        java.util.HashMap<String, String> texts = new java.util.HashMap<>(Map.of("web.a.b", "x"));
        ShippedTexts shipped = new ShippedTexts(Map.of("en", texts));
        texts.put("web.a.c", "y");
        assertThat(shipped.keys()).containsExactly("web.a.b");
        assertThat(shipped.text("fr", "web.a.b")).isEmpty();
    }
}
