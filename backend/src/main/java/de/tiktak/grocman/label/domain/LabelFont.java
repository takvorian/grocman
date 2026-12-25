package de.tiktak.grocman.label.domain;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.apache.fontbox.ttf.CmapLookup;
import org.apache.fontbox.ttf.GlyphData;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.stereotype.Component;

/**
 * The font of the labels: DejaVu Sans Condensed ({@code font/DejaVuSansCondensed.ttf}, licence beside it), which covers
 * Latin, Greek and Cyrillic letters and many symbols and saves width on small labels. It measures texts for the preview
 * and is embedded in the PDF, so both wrap alike on every machine. Ligatures are switched off: a line is as wide as its
 * characters.
 *
 * <p>Combining marks have no width of their own; where their ink lies tells how they are meant to be drawn. Marks of
 * Latin, Greek and Cyrillic letters lie left of the pen, over the letter drawn before them. Marks of Hebrew, Arabic and
 * N'Ko letters lie right of the pen, over the letter drawn after them, and can be wider than it.
 */
@Component
public class LabelFont {

    private static final String RESOURCE = "/font/DejaVuSansCondensed.ttf";
    /** Printed for a character the font does not have (emoji, Chinese …), so that it is not lost silently. */
    private static final int REPLACEMENT = 0xFFFD;
    private static final int MISSING_GLYPH = 0;
    private static final int ELLIPSIS = '…';
    private static final Pattern SPACES = Pattern.compile("\\p{Zs}+");

    /** What a text covers in millimetres, from where its first character starts: its characters and all their ink. */
    record Extent(double left, double right) {

        double width() {
            return right - left;
        }
    }

    /** Horizontal ink of a glyph in font units, from where it is drawn; both 0 without ink. */
    private record Ink(int left, int right) {
    }

    private final byte[] file;
    private final TrueTypeFont metrics;
    private final CmapLookup glyphs;
    private final double unitsPerEm;
    private final double widestAdvance;
    private final Map<Integer, Ink> inks = new ConcurrentHashMap<>();

    LabelFont() {
        try (InputStream resource = LabelFont.class.getResourceAsStream(RESOURCE)) {
            file = resource.readAllBytes();
            metrics = parse();
            glyphs = metrics.getUnicodeCmapLookup();
            unitsPerEm = metrics.getUnitsPerEm();
            widestAdvance = metrics.getHorizontalHeader().getAdvanceWidthMax();
            metrics.getHorizontalMetrics(); // read now: measuring later only reads arrays, from any thread
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    /** The text as it can be printed: composed characters, single spaces, a replacement for what the font lacks. */
    String printable(String text) {
        String composed = SPACES.matcher(Normalizer.normalize(text, Normalizer.Form.NFC)).replaceAll(" ").strip();
        return composed.codePoints()
                .map(character -> glyphs.getGlyphId(character) == MISSING_GLYPH ? REPLACEMENT : character)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    /** Width of a printable text in millimetres. */
    double width(String text, double fontSize) {
        long units = text.codePoints().mapToLong(character -> advance(glyphs.getGlyphId(character))).sum();
        return units / unitsPerEm * fontSize * LabelGeometry.MM_PER_POINT;
    }

    /** The room a printable text needs in the order it is drawn: marks and slanted letters can exceed its width. */
    Extent extent(String text, double fontSize) {
        double millimetresPerUnit = fontSize * LabelGeometry.MM_PER_POINT / unitsPerEm;
        long pen = 0;
        long left = 0;
        long right = 0;
        for (int character : text.codePoints().toArray()) {
            int glyph = glyphs.getGlyphId(character);
            Ink ink = ink(glyph);
            left = Math.min(left, pen + ink.left());
            right = Math.max(right, pen + ink.right());
            pen += advance(glyph);
        }
        return new Extent(left * millimetresPerUnit, Math.max(right, pen) * millimetresPerUnit);
    }

    /** Whether {@code character} is a mark that lies over the letter drawn after it, not over the one before it. */
    boolean isMarkOfNextLetter(int character) {
        Ink ink = ink(glyphs.getGlyphId(character));
        return Character.getType(character) == Character.NON_SPACING_MARK && ink.left() >= 0 && ink.right() > 0;
    }

    private Ink ink(int glyph) {
        return inks.computeIfAbsent(glyph, this::readInk);
    }

    private Ink readInk(int glyph) {
        try {
            GlyphData outline = metrics.getGlyph().getGlyph(glyph);
            return new Ink(outline.getXMinimum(), outline.getXMaximum());
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    /**
     * The least width in millimetres a line of text needs so that every printable character fits it, followed by "…"
     * when the text is cut: the widest advance the font states for any of its characters plus the ellipsis.
     */
    double narrowestLine(double fontSize) {
        return (widestAdvance + advance(glyphs.getGlyphId(ELLIPSIS))) / unitsPerEm * fontSize
                * LabelGeometry.MM_PER_POINT;
    }

    private int advance(int glyph) {
        try {
            return metrics.getAdvanceWidth(glyph);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    /** The font for {@code document}, which embeds the characters used when it is saved and then closes the font. */
    PDFont embedIn(PDDocument document) throws IOException {
        TrueTypeFont font = parse();
        document.registerTrueTypeFontForClosing(font);
        return PDType0Font.load(document, font, true);
    }

    private TrueTypeFont parse() throws IOException {
        TrueTypeFont font = new TTFParser().parse(new RandomAccessReadBuffer(file));
        font.setEnableGsub(false);
        return font;
    }
}
