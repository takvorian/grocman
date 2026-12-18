package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Q-I18N-3, D2, Q-SEC-1: scopes, delivered prefixes and areas of keys. */
class KeyScopeTest {

    @Test
    void deliveredPrefixes_includeCommon_andOnlyTheSignInPageWhenAnonymous() {
        assertThat(KeyScope.WEB.deliveredPrefixes(true)).containsExactly("web.", "common.");
        assertThat(KeyScope.ANDROID.deliveredPrefixes(false)).containsExactly("android.login.", "common.app.");
    }

    @Test
    void parameterValues_areLowerCase() {
        assertThat(KeyScope.fromParameter("web")).contains(KeyScope.WEB);
        assertThat(KeyScope.fromParameter("WEB")).isEmpty();
        assertThat(KeyScope.SERVER.isClientScope()).isFalse();
        assertThat(KeyScope.COMMON.isClientScope()).isFalse();
        assertThat(KeyScope.ANDROID.isClientScope()).isTrue();
    }

    @Test
    void scopeAndAreaOfAKey() {
        assertThat(KeyScope.of("common.enum.Permission.STOCK_READ")).contains(KeyScope.COMMON);
        assertThat(KeyScope.of("other.x")).isEmpty();
        assertThat(KeyScope.areaOf("web.login.submit")).isEqualTo("login");
        assertThat(KeyScope.areaOf("web")).isEmpty();
    }
}
