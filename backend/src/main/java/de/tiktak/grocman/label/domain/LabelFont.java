package de.tiktak.grocman.label.domain;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.regex.Pattern;
import org.apache.fontbox.ttf.CmapLookup;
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
 */
@Component
public class LabelFont {

    private static final String RESOURCE = "/font/DejaVuSansCondensed.ttf";
    /** Printed for a character the font does not have (emoji, Chinese …), so that it is not lost silently. */
    private static final int REPLACEMENT = 0xFFFD;
    private static final int MISSING_GLYPH = 0;
    private static final int ELLIPSIS = '…';
    private static final Pattern SPACES = Pattern.compile("\\p{Zs}+");

    private final byte[] file;
    private final TrueTypeFont metrics;
    private final CmapLookup glyphs;
    private final double unitsPerEm;
    private final double widestAdvance;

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
