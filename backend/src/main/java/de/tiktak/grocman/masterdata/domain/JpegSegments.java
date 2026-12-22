package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * Walks the markers of a JPEG in the order the JDK's decoder (libjpeg) meets them: bytes that are no marker (fill
 * bytes, compressed picture data) are skipped. Every length is checked against the content, so it never throws.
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
    private static final int TEMPORARY = 0x01;
    private static final int FIRST_RESTART = 0xD0;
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

    /**
     * Whether the JDK's decoder can read the picture in reasonable time: at most {@link #MAX_SEGMENTS} segments and
     * {@link #MAX_SCANS} scans, none with an impossible length (behind it the decoder might see other segments than
     * this walk). Streams of tables only in front of the picture count too, as the decoder reads them as well.
     */
    static boolean areBounded(byte[] jpeg) {
        JpegSegments segments = new JpegSegments(jpeg);
        int count = 0;
        int scans = 0;
        for (Segment segment = segments.next(); segment != null; segment = segments.next()) {
            if (segment.marker() == END_OF_IMAGE && scans > 0) {
                return true;
            }
            count += isStandalone(segment.marker()) ? 0 : 1;
            scans += segment.marker() == START_OF_SCAN ? 1 : 0;
            if (segment.isMalformed() || count > MAX_SEGMENTS || scans > MAX_SCANS) {
                return false;
            }
        }
        return true;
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
        int length = (unsigned(position) << Byte.SIZE) | unsigned(position + 1);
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

    /** Markers without length and content: TEM, RST0–RST7, start and end of image. */
    private static boolean isStandalone(int marker) {
        return marker == TEMPORARY || marker >= FIRST_RESTART && marker <= END_OF_IMAGE;
    }

    private int unsigned(int index) {
        return jpeg[index] & BYTE_MASK;
    }
}
