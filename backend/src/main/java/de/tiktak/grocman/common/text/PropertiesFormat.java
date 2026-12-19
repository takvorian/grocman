package de.tiktak.grocman.common.text;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.SequencedMap;
import java.util.TreeMap;

/**
 * Reads and writes text files in the {@code .properties} syntax, always as UTF-8 (shipped files, export and import,
 * W25.4). Non-ASCII characters are written as they are, not as {@code \}{@code uXXXX}; {@code \}{@code uXXXX} escapes
 * are still understood when reading. Reading is strict: invalid UTF-8, a malformed escape and a key that occurs twice
 * are errors instead of being replaced or silently overwritten.
 */
public final class PropertiesFormat {

    private static final char BYTE_ORDER_MARK = '\uFEFF';
    private static final int FIRST_PRINTABLE = 0x20;
    private static final int DELETE = 0x7F;

    private PropertiesFormat() {
    }

    /** Thrown for content that cannot be read; the message is technical and never shown to users. */
    public static class UnreadableException extends Exception {

        private static final long serialVersionUID = 1L;

        public UnreadableException(String message) {
            super(message);
        }
    }

    /** Thrown when a key occurs twice; carries the key. */
    public static class DuplicateKeyException extends UnreadableException {

        private static final long serialVersionUID = 1L;

        private final String key;

        DuplicateKeyException(String key) {
            super("Duplicate key " + key);
            this.key = key;
        }

        public String key() {
            return key;
        }
    }

    /** Decodes strict UTF-8 (a leading byte-order mark is dropped). */
    public static String decodeUtf8(byte[] content) throws UnreadableException {
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content))
                    .toString();
            return !text.isEmpty() && text.charAt(0) == BYTE_ORDER_MARK ? text.substring(1) : text;
        } catch (CharacterCodingException e) {
            throw new UnreadableException("Not UTF-8: " + e.getMessage());
        }
    }

    /** The entries of a properties text in file order. */
    public static SequencedMap<String, String> parse(String content) throws UnreadableException {
        DuplicateDetectingProperties properties = new DuplicateDetectingProperties();
        try {
            properties.load(new StringReader(content));
        } catch (IllegalArgumentException malformedEscape) {
            throw new UnreadableException("Malformed escape: " + malformedEscape.getMessage());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Optional<String> duplicate = properties.duplicate();
        if (duplicate.isPresent()) {
            throw new DuplicateKeyException(duplicate.get());
        }
        return Collections.unmodifiableSequencedMap(properties.entriesInOrder());
    }

    /** Writes the entries sorted by key, one per line, escaped so that {@link #parse} returns them unchanged. */
    public static String write(Map<String, String> entries) {
        StringBuilder out = new StringBuilder();
        new TreeMap<>(entries).forEach((key, value) -> {
            escape(key, true, out);
            out.append('=');
            escape(value, false, out);
            out.append('\n');
        });
        return out.toString();
    }

    private static void escape(String text, boolean isKey, StringBuilder out) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\f' -> out.append("\\f");
                case '=', ':', '#', '!' -> out.append('\\').append(c);
                case ' ' -> out.append(isKey || i == 0 ? "\\ " : " ");
                default -> appendPlain(c, out);
            }
        }
    }

    private static void appendPlain(char c, StringBuilder out) {
        if (c < FIRST_PRINTABLE || c == DELETE) {
            out.append(String.format("\\u%04x", (int) c));
        } else {
            out.append(c);
        }
    }

    /** {@link Properties#load} calls {@code put} for every entry: keeps the order and notices the first duplicate. */
    private static final class DuplicateDetectingProperties extends Properties {

        private static final long serialVersionUID = 1L;

        private final transient LinkedHashMap<String, String> ordered = new LinkedHashMap<>();
        private transient String duplicate;

        @Override
        public synchronized Object put(Object key, Object value) {
            if (ordered.putIfAbsent((String) key, (String) value) != null && duplicate == null) {
                duplicate = (String) key;
            }
            return super.put(key, value);
        }

        Optional<String> duplicate() {
            return Optional.ofNullable(duplicate);
        }

        LinkedHashMap<String, String> entriesInOrder() {
            return ordered;
        }
    }
}
