package de.tiktak.grocman.common.text;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** W06.5, W00.6: CSV as spreadsheets read and write it. */
class CsvFormatTest {

    private static final int MANY = 100;

    private static CsvFormat.Table read(String text) throws PropertiesFormat.UnreadableException {
        return CsvFormat.read(text.getBytes(StandardCharsets.UTF_8), MANY);
    }

    @Test // W06.5: German files have a semicolon and a decimal comma, English ones a comma and a decimal point
    void dialect_followsTheLanguage() {
        assertThat(CsvFormat.Dialect.of(Locale.GERMAN)).isEqualTo(CsvFormat.Dialect.SEMICOLON);
        assertThat(CsvFormat.Dialect.of(Locale.ENGLISH)).isEqualTo(CsvFormat.Dialect.COMMA);
        assertThat(CsvFormat.Dialect.SEMICOLON.separator()).isEqualTo(';');
        assertThat(CsvFormat.Dialect.SEMICOLON.decimalMark()).isEqualTo(',');
        assertThat(CsvFormat.Dialect.COMMA.separator()).isEqualTo(',');
        assertThat(CsvFormat.Dialect.COMMA.decimalMark()).isEqualTo('.');
    }

    @Test // W06.5: byte-order mark, CRLF, quotes only where needed
    void write_quotesOnlyWhatNeedsIt() {
        assertThat(new String(CsvFormat.write(CsvFormat.Dialect.SEMICOLON, List.of(List.of("a;b", "c,d", "e\"f"),
                List.of("one\ntwo", "", "ü"))), StandardCharsets.UTF_8))
                .isEqualTo("\uFEFF\"a;b\";c,d;\"e\"\"f\"\r\n\"one\ntwo\";;ü\r\n");
    }

    @ParameterizedTest // W06.5: what was written is read back
    @EnumSource(CsvFormat.Dialect.class)
    void roundTrip_keepsEveryCell(CsvFormat.Dialect dialect) throws Exception {
        List<List<String>> lines = List.of(List.of("name", "note" + dialect.separator()),
                List.of("Käse; mild, \"jung\"", "one\r\ntwo\nthree\r"), List.of("", "\""), List.of("last", ""));

        CsvFormat.Table table = CsvFormat.read(CsvFormat.write(dialect, lines), MANY);

        assertThat(table.dialect()).isEqualTo(dialect);
        assertThat(table.lines()).extracting(CsvFormat.Line::cells).isEqualTo(lines);
    }

    @ParameterizedTest // W06.5: spreadsheets must not run a text as a formula; the import gets the text back
    @ValueSource(strings = {"=1+1", "+49", "-x", "@sum", "\tx", "\rx", "  =1", "\u00A0=1", "\uFF1D1", "'=1", "''-1"})
    void formulas_areNeutralised(String text) {
        assertThat(CsvFormat.neutralise(text)).isEqualTo("'" + text);
        assertThat(CsvFormat.restore("'" + text)).isEqualTo(text);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "'", "Milk", "'s Hertog", "''", "a=1", "1-2", " x"})
    void otherTexts_stayAsTheyAre(String text) {
        assertThat(CsvFormat.neutralise(text)).isEqualTo(text);
        assertThat(CsvFormat.restore(text)).isEqualTo(text);
    }

    @Test // W06.5: rows are counted as a spreadsheet does; every line end is understood
    void read_leavesOutBlankLines_andCountsThem() throws Exception {
        assertThat(read("\na,b\r\n1,2\r , \n\"3\n4\",5\n6").lines()).containsExactly(
                new CsvFormat.Line(2, List.of("a", "b")), new CsvFormat.Line(3, List.of("1", "2")),
                new CsvFormat.Line(5, List.of("3\n4", "5")), new CsvFormat.Line(6, List.of("6")));
        assertThat(read("").lines()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a,b\n\"1,2", "a\n\"1\"2", "a\n\"1\" ,2"})
    void misplacedQuotes_areRefused(String text) {
        assertThatThrownBy(() -> read(text)).isInstanceOf(PropertiesFormat.UnreadableException.class);
    }

    @Test
    void otherEncodings_areRefused() {
        assertThatThrownBy(() -> CsvFormat.read("ä".getBytes(StandardCharsets.ISO_8859_1), MANY))
                .isInstanceOf(PropertiesFormat.UnreadableException.class);
    }

    @Test
    void linesBeyondTheLimit_areRefused() throws Exception {
        byte[] file = "a\n\n1\n2\n\n".getBytes(StandardCharsets.UTF_8);
        assertThat(CsvFormat.read(file, 3).lines()).hasSize(3);
        assertThatThrownBy(() -> CsvFormat.read(file, 2)).isInstanceOf(CsvFormat.TooManyLinesException.class);
    }
}
