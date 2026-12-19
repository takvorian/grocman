package de.tiktak.grocman.common.text;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** W25.4: the properties format reads and writes UTF-8 without surprises. */
class PropertiesFormatTest {

    @Test
    void roundTrip_keepsEveryCharacter() throws Exception {
        Map<String, String> texts = new LinkedHashMap<>();
        texts.put("web.a.umlauts", "Kühlen ab – Größe ß € 😀");
        texts.put("web.a.separators", "a = b : c");
        texts.put("web.a.backslash", "C:\\path\\{0}");
        texts.put("web.a.lines", "one\ntwo\r\nthree\tend");
        texts.put("web.a.leading", "  two spaces, trailing ");
        texts.put("web.a.comment", "#not a comment !either");
        texts.put("web.a.control", "bell\u0007");
        texts.put("web.a.empty", "");

        String written = PropertiesFormat.write(texts);

        assertThat(written).contains("Kühlen ab").doesNotContain("\\u00fc");
        assertThat(PropertiesFormat.parse(written)).isEqualTo(texts);
    }

    @Test
    void write_sortsByKey() {
        assertThat(PropertiesFormat.write(Map.of("b", "2", "a", "1"))).isEqualTo("a=1\nb=2\n");
    }

    @Test
    void parse_keepsFileOrder_andUnderstandsUnicodeEscapes() throws Exception {
        assertThat(PropertiesFormat.parse("z=\\u00e4\na = b\n# comment\n").sequencedKeySet()).containsExactly("z", "a");
        assertThat(PropertiesFormat.parse("z=\\u00e4").get("z")).isEqualTo("ä");
    }

    @Test
    void duplicateKey_isAnError() {
        assertThatThrownBy(() -> PropertiesFormat.parse("a=1\nb=2\na=3\n"))
                .isInstanceOfSatisfying(PropertiesFormat.DuplicateKeyException.class,
                        e -> assertThat(e.key()).isEqualTo("a"));
    }

    @Test
    void malformedEscape_isAnError() {
        assertThatThrownBy(() -> PropertiesFormat.parse("a=\\u12")).isInstanceOf(PropertiesFormat.UnreadableException.class);
    }

    @Test
    void decode_isStrictUtf8_andDropsTheByteOrderMark() throws Exception {
        assertThat(PropertiesFormat.decodeUtf8("\uFEFFa=ä".getBytes(StandardCharsets.UTF_8))).isEqualTo("a=ä");
        assertThatThrownBy(() -> PropertiesFormat.decodeUtf8("a=ä".getBytes(StandardCharsets.ISO_8859_1)))
                .isInstanceOf(PropertiesFormat.UnreadableException.class);
    }
}
