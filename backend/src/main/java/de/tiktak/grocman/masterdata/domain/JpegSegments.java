package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * Walks the markers of a JPEG in the order the JDK's decoder (libjpeg) meets them: bytes that are no marker (fill
 * bytes, compressed picture data) are skipped. Every length is checked against the content, so it never throws.
 *
 * <p>The walk must see at least everything the decoder visits, or a crafted file hides segments and scans from the
 * limits. So it jumps over a content exactly where the decoder does ({@code read_markers} in {@code jdmarker.c}):
 * jumping where the decoder searches on hides that content, and searching where the decoder jumps is no better,
 * because a false end of image or a false length in there leads the walk past what follows. In compressed picture data
 * both stop at any marker but an escaped 0xFF, and the decoder's search for a lost restart marker never jumps.
 */
final class JpegSegments {

    static final int START_OF_SCAN = 0xDA;
    static final int END_OF_IMAGE = 0xD9;
    static final int APP1 = 0xE1;

    /**
     * Most segments of a readable JPEG. The time the JDK's decoder needs for application segments grows faster than
     * the square of their number (40,000 empty ones: a minute); a camera's file has a few dozen, and even 10 MiB of
     * full segments are only 160.
     */
    static final int MAX_SEGMENTS = 1_000;
    /**
     * Most scans of a readable JPEG. Each scan of a progressive JPEG makes the decoder visit every pixel again, however
     * few bytes the scan has; encoders write about ten.
     */
    static final int MAX_SCANS = 20;

    private static final int BYTE_MASK = 0xFF;
    private static final int MARKER = 0xFF;
    private static final int FIRST_FRAME = 0xC0;
    private static final int LAST_FRAME = 0xCF;
    private static final int HUFFMAN_TABLES = 0xC4;
    private static final int JPEG_EXTENSION = 0xC8;
    private static final int ARITHMETIC_CONDITIONING = 0xCC;
    private static final int FIRST_RESTART = 0xD0;
    private static final int HIERARCHICAL_PROGRESSION = 0xDE;
    private static final int EXPAND_REFERENCE = 0xDF;
    private static final int FIRST_RESERVED_EXTENSION = 0xF0;
    private static final int LAST_RESERVED_EXTENSION = 0xFD;
    private static final int PROGRESSIVE_FRAME = 0xC2;
    private static final int ARITHMETIC_PROGRESSIVE_FRAME = 0xCA;
    /** Content of a frame header: precision (1 byte), height (2), width (2), number of components (1), … */
    private static final int HEIGHT_OFFSET = 1;
    private static final int WIDTH_OFFSET = 3;
    private static final int COMPONENTS_OFFSET = 5;
    /** The length field counts itself. */
    private static final int LENGTH_FIELD = 2;

    private final byte[] jpeg;
    private int position;

    JpegSegments(byte[] jpeg) {
        this.jpeg = jpeg;
    }

    /**
     * A marker with its content.
     *
     * @param start first byte of the content
     * @param end first byte after it, at most the end of the file; before {@code start} when the length is a lie
     */
    record Segment(int marker, int start, int end) {

        boolean isMalformed() {
            return end < start;
        }
    }

    /** The size of a picture in pixels. */
    record Size(int width, int height) {

        private static final Size NONE = new Size(0, 0);

        long pixels() {
            return (long) width * height;
        }
    }

    /**
     * What the decoder will have to do for a picture.
     *
     * @param bounded at most {@link #MAX_SEGMENTS} segments and {@link #MAX_SCANS} scans, none with an impossible
     *     length (behind it the decoder might see other segments than the walk); if not, the walk ended early
     * @param size the size in the frame header (the largest one; the decoder uses the first and fails at a second),
     *     0 × 0 without a header
     * @param multiScan whether the picture comes in several scans, so that the decoder keeps the coefficients of all of
     *     it in memory. It decides that at the first scan ({@code initial_setup} in {@code jdinput.c}): the frame is
     *     progressive or the scan lacks a component, even if no other scan follows. More than one scan counts too.
     */
    record Structure(boolean bounded, Size size, boolean multiScan) {
    }

    /** Streams of tables only in front of the picture count too, as the decoder reads them as well. */
    static Structure structureOf(byte[] jpeg) {
        JpegSegments segments = new JpegSegments(jpeg);
        Size size = Size.NONE;
        int count = 0;
        int scans = 0;
        int components = 0;
        boolean multiScan = false;
        for (Segment segment = segments.next(); segment != null; segment = segments.next()) {
            if (segment.marker() == END_OF_IMAGE && scans > 0) {
                break;
            }
            count += isStandalone(segment.marker()) ? 0 : 1;
            if (segment.marker() == START_OF_SCAN) {
                scans++;
                multiScan |= scans > 1 || segments.firstByte(segment) < components;
            }
            if (segment.isMalformed() || count > MAX_SEGMENTS || scans > MAX_SCANS) {
                return new Structure(false, size, multiScan);
            }
            if (isFrame(segment.marker()) && segment.start() + COMPONENTS_OFFSET < segment.end()) {
                Size frame = segments.frameSize(segment);
                size = frame.pixels() > size.pixels() ? frame : size;
                components = Math.max(components, segments.unsigned(segment.start() + COMPONENTS_OFFSET));
                multiScan |= isProgressive(segment.marker());
            }
        }
        return new Structure(true, size, multiScan);
    }

    private Size frameSize(Segment frame) {
        return new Size(unsigned16(frame.start() + WIDTH_OFFSET), unsigned16(frame.start() + HEIGHT_OFFSET));
    }

    /** The first byte of the content (of a scan: its number of components), 0 without content. */
    private int firstByte(Segment segment) {
        return segment.start() < segment.end() ? unsigned(segment.start()) : 0;
    }

    private static boolean isProgressive(int frameMarker) {
        return frameMarker == PROGRESSIVE_FRAME || frameMarker == ARITHMETIC_PROGRESSIVE_FRAME;
    }

    /** The next marker, {@code null} at the end of the content. */
    @Nullable Segment next() {
        int marker = nextMarker();
        if (marker < 0 || isStandalone(marker)) {
            return marker < 0 ? null : new Segment(marker, position, position);
        }
        if (position + LENGTH_FIELD > jpeg.length) {
            position = jpeg.length;
            return null;
        }
        int length = unsigned16(position);
        int start = position + LENGTH_FIELD;
        int end = Math.min(position + length, jpeg.length);
        position = length < LENGTH_FIELD ? jpeg.length : end;
        return new Segment(marker, start, end);
    }

    /** The code after the next 0xFF bytes, -1 at the end; 0xFF followed by 0 is an escaped byte of picture data. */
    private int nextMarker() {
        while (position < jpeg.length) {
            boolean marked = false;
            while (position < jpeg.length && unsigned(position) == MARKER) {
                marked = true;
                position++;
            }
            if (position < jpeg.length) {
                int code = unsigned(position++);
                if (marked && code != 0) {
                    return code;
                }
            }
        }
        return -1;
    }

    /**
     * Markers the decoder reads no length for: TEM and the reserved codes below the frame headers, RST0–RST7, start and
     * end of image, DHP, EXP and the reserved JPG0–JPG13. The reserved ones may have a length by the standard, but the
     * decoder only warns and searches for the next marker right behind the code.
     */
    private static boolean isStandalone(int marker) {
        return marker < FIRST_FRAME
                || marker >= FIRST_RESTART && marker <= END_OF_IMAGE
                || marker == HIERARCHICAL_PROGRESSION || marker == EXPAND_REFERENCE
                || marker >= FIRST_RESERVED_EXTENSION && marker <= LAST_RESERVED_EXTENSION;
    }

    private static boolean isFrame(int marker) {
        return marker >= FIRST_FRAME && marker <= LAST_FRAME && marker != HUFFMAN_TABLES && marker != JPEG_EXTENSION
                && marker != ARITHMETIC_CONDITIONING;
    }

    private int unsigned16(int index) {
        return (unsigned(index) << Byte.SIZE) | unsigned(index + 1);
    }

    private int unsigned(int index) {
        return jpeg[index] & BYTE_MASK;
    }
}
