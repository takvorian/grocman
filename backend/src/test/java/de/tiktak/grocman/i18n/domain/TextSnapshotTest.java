package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Q-I18N-3, Q-I18N-5: lookup chain, English fallback, delivered content and entity tags. */
class TextSnapshotTest {

    private final TextSnapshot snapshot = new TextSnapshot(Set.of("de", "pt-BR", "pt"), "de", List.of(
            new TextRow("web.a.one", "en", "One"),
            new TextRow("web.a.two", "en", "Two"),
            new TextRow("web.login.title", "en", "Sign in"),
            new TextRow("common.app.name", "en", "GrocMan"),
            new TextRow("common.enum.X.A", "en", "A"),
            new TextRow("server.error.X", "en", "Error"),
            new TextRow("android.a.one", "en", "App one"),
            new TextRow("web.a.one", "de", "Eins"),
            new TextRow("web.a.one", "pt", "Um"),
            new TextRow("web.a.two", "pt-BR", "Dois"),
            new TextRow("web.a.two", "fr", "Deux")));

    @Test
    void supportedLocales_areTheActiveLanguagesAndEnglish_rowsOfOthersAreIgnored() {
        assertThat(snapshot.supportedLocales()).containsExactlyInAnyOrder(Locale.ENGLISH, Locale.GERMAN,
                Locale.forLanguageTag("pt-BR"), Locale.forLanguageTag("pt"));
    }

    @Test // API-C-5 (review H6): the default language when it is active, else English
    void defaultLocale_isTheActiveDefaultLanguage_elseEnglish() {
        assertThat(snapshot.defaultLocale()).isEqualTo(Locale.GERMAN);
        assertThat(new TextSnapshot(Set.of("de"), "fr", List.of()).defaultLocale()).isEqualTo(Locale.ENGLISH);
    }

    @Test
    void text_searchesExactTagThenBaseLanguageThenEnglish() {
        assertThat(snapshot.text("web.a.two", Locale.forLanguageTag("pt-BR"))).contains("Dois");
        assertThat(snapshot.text("web.a.one", Locale.forLanguageTag("pt-BR"))).contains("Um");
        assertThat(snapshot.text("web.a.one", Locale.forLanguageTag("de-AT"))).contains("Eins");
        assertThat(snapshot.text("web.a.two", Locale.GERMAN)).contains("Two");
        assertThat(snapshot.text("web.a.one", Locale.forLanguageTag("ja"))).contains("One");
        assertThat(snapshot.text("web.a.two", Locale.FRENCH)).contains("Two");
        assertThat(snapshot.text("web.a.unknown", Locale.GERMAN)).isEmpty();
    }

    @Test
    void servingLanguage_isTheCodeOrItsBaseLanguage() {
        assertThat(snapshot.servingLanguage("de-AT")).contains("de");
        assertThat(snapshot.servingLanguage("pt-BR")).contains("pt-BR");
        assertThat(snapshot.servingLanguage("ja")).isEmpty();
    }

    @Test
    void delivery_isComplete_andContainsOnlyTheScopeAndCommon() {
        TextDelivery delivery = snapshot.delivery("de", KeyScope.WEB.deliveredPrefixes(true));
        assertThat(delivery.texts()).containsExactly(
                org.assertj.core.api.Assertions.entry("common.app.name", "GrocMan"),
                org.assertj.core.api.Assertions.entry("common.enum.X.A", "A"),
                org.assertj.core.api.Assertions.entry("web.a.one", "Eins"),
                org.assertj.core.api.Assertions.entry("web.a.two", "Two"),
                org.assertj.core.api.Assertions.entry("web.login.title", "Sign in"));
    }

    @Test
    void anonymousDelivery_isTheSignInPageOnly_withADifferentEntityTag() {
        TextDelivery anonymous = snapshot.delivery("de", KeyScope.WEB.deliveredPrefixes(false));
        TextDelivery full = snapshot.delivery("de", KeyScope.WEB.deliveredPrefixes(true));
        assertThat(anonymous.texts()).containsOnlyKeys("web.login.title", "common.app.name");
        assertThat(anonymous.entityTag()).isNotEqualTo(full.entityTag()).matches("^\"[0-9a-f]{64}\"$");
        assertThat(snapshot.delivery("de", KeyScope.WEB.deliveredPrefixes(true))).isSameAs(full);
    }

    @Test
    void entityTag_dependsOnTheContent() {
        TextSnapshot changed = new TextSnapshot(Set.of("de"), "en", List.of(new TextRow("web.a.one", "en", "One"),
                new TextRow("web.a.one", "de", "Eins!")));
        TextSnapshot same = new TextSnapshot(Set.of("de"), "en", List.of(new TextRow("web.a.one", "en", "One"),
                new TextRow("web.a.one", "de", "Eins")));
        TextSnapshot original = new TextSnapshot(Set.of("de"), "en", List.of(new TextRow("web.a.one", "en", "One"),
                new TextRow("web.a.one", "de", "Eins")));
        List<String> prefixes = KeyScope.WEB.deliveredPrefixes(true);
        assertThat(changed.delivery("de", prefixes).entityTag()).isNotEqualTo(original.delivery("de", prefixes).entityTag());
        assertThat(same.delivery("de", prefixes).entityTag()).isEqualTo(original.delivery("de", prefixes).entityTag());
    }
}
