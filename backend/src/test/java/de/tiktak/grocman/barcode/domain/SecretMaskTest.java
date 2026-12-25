package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Q-SEC-9, W23.4: the secrets of a service in what the test with a barcode shows. */
class SecretMaskTest {

    private static String hide(String key, String text) {
        return new SecretMask(key, Map.of()).hide(text);
    }

    @ParameterizedTest // plain, percent-encoded in both cases, partly encoded, escaped in JSON or HTML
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
            a/b+c d     | <a%2Fb%2Bc+d>         | <***>
            a/b+c d     | <a&#47;b&#x2B;c&#032;d> | <***>
            a&b<c>"'    | <a&amp;b&lt;c&GT;&quot;&apos;> | <***>
            a&#4;bcd    | <a&#4;bcd>            | <***>
            a%zz&#;b    | <a%zz&#;b>            | <***>
            abcabcabd   | abcabcabcabd          | abc***
            secret      | %secret\\secret&secret\\u00secret&#secret | %***\\***&***\\u00***&#***
            secret      | secret%2,secret\\,secret&#1 | ***%2,***\\,***&#1
            secret      | secretsecret          | ******
            abab        | xababab               | x***
            secret      | secret,Xsecrets,secre | ***,X***s,secre
            """)
    void everyFormOfASecret_isHidden(String key, String text, String shown) {
        assertThat(hide(key, text)).isEqualTo(shown);
    }

    @Test // nobody can keep it secret, and the answer stays readable
    void aValueOfThreeCharacters_isNotHidden() {
        assertThat(hide("abc", "abc 1")).isEqualTo("abc 1");
        assertThat(hide("abcd", "abcd 1")).isEqualTo("*** 1");
        assertThat(new SecretMask(null, Map.of("X-Version", "1", "Accept-Language", "de")).hide("1 Nudeln"))
                .isEqualTo("1 Nudeln");
    }

    @Test
    void aSecretInsideAnother_doesNotSplitIt() {
        assertThat(new SecretMask("token", Map.of("X-Access", "token-long")).hide("token-long token"))
                .isEqualTo("*** ***");
    }

    @Test
    void theTokenOfAHeader_isHiddenWithoutItsScheme() {
        assertThat(new SecretMask(null, Map.of("X-Access", "Bearer abcdef")).hide("bad token abcdef"))
                .isEqualTo("bad token ***");
    }

    @ParameterizedTest // the name of the header decides, in any case
    @ValueSource(strings = {"Authorization", "Proxy-Authorization", "cookie", "X-API-KEY", "X-Access-Token",
            "client_secret", "X-Auth", "X-Password", "Session-Id", "X-Passwd", "DB-PWD", "X-Credentials",
            "X-Signature"})
    void theValueOfAHeaderNamedLikeACredential_isOne(String name) {
        SecretMask mask = new SecretMask(null, Map.of(name, "Bearer ab/12"));

        assertThat(mask.holdsCredential("https://example.org/?t=ab%2f12")).isTrue();
        assertThat(mask.holdsCredential("https://example.org/?t=ab")).isFalse();
    }

    @ParameterizedTest // a service may repeat only one of the values; short ones and the scheme are ordinary words
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            Cookie        | session=abcdef0123; lang=de            | abcdef0123  | lang=de de session Basic
            Cookie        | lang=de;id="abc/123";x=1               | abc%2F123   | lang=de id= x=1
            Authorization | Token token="abcdef0123", user=ab      | abcdef0123  | Token token= user=ab
            Authorization | Bearer abcdef0123                      | abcdef0123  | Bearer
            Authorization | Basic dXNlcjpwYXNz==                   | dXNlcjpwYXNz== | Basic
            X-Api-Key     | abcd1234,efgh5678                      | efgh5678    | abcd efgh
            """)
    void everyPartOfACredential_isOne(String name, String value, String repeated, String ordinary) {
        SecretMask mask = new SecretMask(null, Map.of(name, value));

        assertThat(mask.holdsCredential("x " + repeated + " y")).isTrue();
        assertThat(mask.hide("x " + repeated + " y")).isEqualTo("x *** y");
        assertThat(mask.holdsCredential(value)).isTrue();
        assertThat(mask.holdsCredential(ordinary)).isFalse();
    }

    @Test // however long it is
    void theValueOfAnotherHeader_isAnOrdinaryWord() {
        SecretMask mask = new SecretMask("key/1", Map.of("Accept-Language", "de-DE,de;q=0.9,en;q=0.8", "X-Scope",
                "product"));

        assertThat(mask.holdsCredential("product de-DE,de;q=0.9,en;q=0.8")).isFalse();
        assertThat(mask.hide("product")).isEqualTo("***");
        assertThat(mask.holdsCredential("product key/1")).isTrue();
    }

    @Test // W23.3: a secret across the place where the answer is cut off does not show its first part
    void theRawAnswer_isMaskedBeforeItIsCutOff() {
        String before = "x".repeat(RawAnswer.MAX_LENGTH - 5);

        RawAnswer shown = RawAnswer.of(200, before + "abcdef0123" + "y".repeat(50))
                .shown(new SecretMask("abcdef0123", Map.of())::hide);

        assertThat(shown.body()).isEqualTo(before + "***yy");
        assertThat(shown.truncated()).isTrue();
    }

    @ParameterizedTest // the largest answer, made to be slow; quadratic in either length it takes minutes
    @ValueSource(strings = {"%", "\\", "&", "&#", "k", "%6b", "+"})
    void theTime_growsOnlyWithTheAnswer(String repeated) {
        Map<String, String> headers = new HashMap<>();
        for (int index = 0; index < 10; index++) {
            headers.put("X-Token-" + index, "k".repeat(4000 + index) + "!");
        }
        String answer = repeated.repeat(ServiceRequests.MAX_BYTES / repeated.length());

        String shown = assertTimeoutPreemptively(Duration.ofSeconds(20),
                () -> new SecretMask("%".repeat(4000) + "!", headers).hide(answer));

        assertThat(shown).isEqualTo(answer);
    }
}
