package de.tiktak.grocman.common.text;

import java.nio.charset.StandardCharsets;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Reads and writes CSV files as spreadsheets do (W06.5), the same way as the CSV export of the web lists (W00.6):
 * UTF-8 with byte-order mark, lines end with CRLF, fields quoted per RFC 4180. Languages with a decimal comma use the
 * separator {@code ;}, the others {@code ,}. Reading recognises the dialect from the header line; the byte-order mark
 * is optional and every kind of line end is understood. Reading is strict about what cannot be read for certain:
 * invalid UTF-8, a quote that is never closed, or text after a closing quote.
 */
public final class CsvFormat {

    private static final char BYTE_ORDER_MARK = '\uFEFF';
    private static final String LINE_END = "\r\n";
    private static final char QUOTE = '"';
    private static final char NEUTRALISER = '\'';
    /**
     * What a spreadsheet may run as a formula: tab or CR at the beginning, or {@code = + - @} (also full-width) as
     * first character after white space. Apostrophes before it belong to a text that was neutralised already. The
     * runs never give back a character (possessive), so that a cell is judged in linear time.
     */
    private static final Pattern FORMULA = Pattern.compile(
            "'*+(?:[\\t\\r]|[\\s\\p{Z}]*+[=+\\-@\\x{FF1D}\\x{FF0B}\\x{FF0D}\\x{FF20}])");

    /** Separator and decimal mark, which belong together. */
    public enum Dialect {
        /** German and other languages with a decimal comma. */
        SEMICOLON(';', ','),
        /** English. */
        COMMA(',', '.');

        private final char separator;
        private final char decimalMark;

        Dialect(char separator, char decimalMark) {
            this.separator = separator;
            this.decimalMark = decimalMark;
        }

        /** What a spreadsheet in this language expects. */
        public static Dialect of(Locale locale) {
            return DecimalFormatSymbols.getInstance(locale).getDecimalSeparator() == SEMICOLON.decimalMark
                    ? SEMICOLON : COMMA;
        }

        public char separator() {
            return separator;
        }

        public char decimalMark() {
            return decimalMark;
        }
    }

    /**
     * One line of a file, possibly over several lines of text.
     *
     * @param number its row in a spreadsheet, the header being 1
     */
    public record Line(int number, List<String> cells) {
    }

    /** A file as read; lines without any content are left out. */
    public record Table(Dialect dialect, List<Line> lines) {
    }

    /** Thrown when a file has more lines than the caller takes. */
    public static class TooManyLinesException extends PropertiesFormat.UnreadableException {

        private static final long serialVersionUID = 1L;

        TooManyLinesException(int maxLines) {
            super("More than " + maxLines + " lines");
        }
    }

    private CsvFormat() {
    }

    /** The whole file. */
    public static byte[] write(Dialect dialect, List<List<String>> lines) {
        StringBuilder out = new StringBuilder().append(BYTE_ORDER_MARK);
        for (List<String> cells : lines) {
            for (int index = 0; index < cells.size(); index++) {
                if (index > 0) {
                    out.append(dialect.separator);
                }
                appendCell(cells.get(index), dialect.separator, out);
            }
            out.append(LINE_END);
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void appendCell(String text, char separator, StringBuilder out) {
        boolean quoted = text.chars().anyMatch(c -> c == separator || c == QUOTE || c == '\r' || c == '\n');
        if (quoted) {
            out.append(QUOTE).append(text.replace("\"", "\"\"")).append(QUOTE);
        } else {
            out.append(text);
        }
    }

    /** A text cell that no spreadsheet runs as a formula: one that looks like a formula gets a leading apostrophe. */
    public static String neutralise(String text) {
        return FORMULA.matcher(text).lookingAt() ? NEUTRALISER + text : text;
    }

    /** The text before {@link #neutralise}; every text comes back unchanged. */
    public static String restore(String cell) {
        return !cell.isEmpty() && cell.charAt(0) == NEUTRALISER && FORMULA.matcher(cell.substring(1)).lookingAt()
                ? cell.substring(1) : cell;
    }

    /**
     * Reads a file.
     *
     * @param maxLines most lines with content, the header included
     * @throws TooManyLinesException when there are more
     * @throws PropertiesFormat.UnreadableException for invalid UTF-8 or misplaced quotes
     */
    public static Table read(byte[] content, int maxLines) throws PropertiesFormat.UnreadableException {
        return new Reader(PropertiesFormat.decodeUtf8(content), maxLines).read();
    }

    private static final class Reader {

        private final String text;
        private final int maxLines;
        private final Dialect dialect;
        private final List<Line> lines = new ArrayList<>();
        private int position;

        Reader(String text, int maxLines) {
            this.text = text;
            this.maxLines = maxLines;
            this.dialect = dialectOf(text);
        }

        /** The header decides; names of columns contain neither separator. */
        private static Dialect dialectOf(String text) {
            String header = text.lines().filter(line -> !UniqueNames.isBlank(line)).findFirst().orElse("");
            return header.indexOf(Dialect.SEMICOLON.separator) >= 0 ? Dialect.SEMICOLON : Dialect.COMMA;
        }

        Table read() throws PropertiesFormat.UnreadableException {
            for (int number = 1; position < text.length(); number++) {
                List<String> cells = readLine();
                if (cells.stream().allMatch(UniqueNames::isBlank)) {
                    continue;
                }
                if (lines.size() == maxLines) {
                    throw new TooManyLinesException(maxLines);
                }
                lines.add(new Line(number, cells));
            }
            return new Table(dialect, lines);
        }

        private List<String> readLine() throws PropertiesFormat.UnreadableException {
            List<String> cells = new ArrayList<>();
            cells.add(readCell());
            while (position < text.length() && text.charAt(position) == dialect.separator) {
                position++;
                cells.add(readCell());
            }
            skipLineEnd();
            return cells;
        }

        private String readCell() throws PropertiesFormat.UnreadableException {
            if (position < text.length() && text.charAt(position) == QUOTE) {
                return readQuoted();
            }
            int start = position;
            while (!atEndOfCell()) {
                position++;
            }
            return text.substring(start, position);
        }

        private String readQuoted() throws PropertiesFormat.UnreadableException {
            StringBuilder cell = new StringBuilder();
            position++;
            while (true) {
                int quote = text.indexOf(QUOTE, position);
                if (quote < 0) {
                    throw new PropertiesFormat.UnreadableException("A quote is never closed");
                }
                cell.append(text, position, quote);
                position = quote + 1;
                if (atEndOfCell()) {
                    return cell.toString();
                }
                if (text.charAt(position) != QUOTE) {
                    throw new PropertiesFormat.UnreadableException("Text after a closing quote");
                }
                cell.append(QUOTE);
                position++;
            }
        }

        private boolean atEndOfCell() {
            return position == text.length() || text.charAt(position) == dialect.separator || atLineEnd();
        }

        private boolean atLineEnd() {
            return text.charAt(position) == '\r' || text.charAt(position) == '\n';
        }

        private void skipLineEnd() {
            if (text.startsWith(LINE_END, position)) {
                position += LINE_END.length();
            } else if (position < text.length()) {
                position++;
            }
        }
    }
}
