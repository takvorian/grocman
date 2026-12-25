package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Q-SEC-9, W23.4: the secrets of a service in what the test with a barcode shows. */
class SecretMaskTest {

    private static String hide(String key, String text) {
        return new SecretMask(key, List.of()).hide(text);
    }

    @ParameterizedTest // plain, percent-encoded in both cases, partly encoded, escaped in JSON
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            a/b+c d     | <a/b+c d>             | <***>
            a/b+c d     | <a%2Fb%2Bc%20d>       | <***>
            a/b+c d     | <a%2fb%2bc%20d>       | <***>
            a/b+c d     | <a/b%2Bc%20d>         | <***>
            a/b+c d     | <a\\/b+c d>           | <***>
            a/b+c d     | <a\\u002fb\\u002Bc d> | <***>
            sec"ret     | "sec\\"ret"           | "***"
            sec\\ret    | "sec\\\\ret"          | "***"
            sec\\\\ret  | "sec\\\\ret"          | "***"
            100%25      | <100%25>              | <***>
            100%25      | <100%2525>            | <***>
            secret      | secret,Xsecrets,secre | ***,X***s,secre
            """)
    void everyFormOfASecret_isHidden(String key, String text, String shown) {
        assertThat(hide(key, text)).isEqualTo(shown);
    }

    @Test // nobody can keep it secret, and the answer stays readable
    void aValueOfThreeCharacters_isNotHidden() {
        assertThat(hide("abc", "abc 1")).isEqualTo("abc 1");
        assertThat(hide("abcd", "abcd 1")).isEqualTo("*** 1");
        assertThat(new SecretMask(null, List.of("1", "de")).hide("1 Nudeln")).isEqualTo("1 Nudeln");
    }

    @Test
    void aSecretInsideAnother_doesNotSplitIt() {
        assertThat(new SecretMask("token", List.of("token-long")).hide("token-long token")).isEqualTo("*** ***");
    }

    @Test
    void theTokenOfAHeader_isHiddenWithoutItsScheme() {
        assertThat(new SecretMask(null, List.of("Bearer abcdef")).hide("bad token abcdef")).isEqualTo("bad token ***");
    }

    @Test // the key always, a header value only when it is too long to be there by chance
    void aCredential_isRecognised() {
        SecretMask mask = new SecretMask("key/1", List.of("product", "Bearer 0123456789abcdef"));

        assertThat(mask.holdsCredential("https://example.org/?k=key%2f1")).isTrue();
        assertThat(mask.holdsCredential("https://example.org/?k=0123456789abcdef")).isTrue();
        assertThat(mask.holdsCredential("https://example.org/product/1.jpg")).isFalse();
    }
}
