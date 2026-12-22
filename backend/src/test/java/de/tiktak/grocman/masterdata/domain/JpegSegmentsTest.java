package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.JpegSegments.Segment;
import de.tiktak.grocman.masterdata.domain.JpegSegments.Size;
import de.tiktak.grocman.masterdata.domain.JpegSegments.Structure;
import java.io.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;

/** FM-L-2: the limits on the structure of an uploaded JPEG, checked before the decoder sees it. */
class JpegSegmentsTest {

    private static final int[] START = {0xFF, 0xD8};
    private static final int[] APP1 = {0xFF, 0xE1, 0, 2};
    private static final int[] SCAN = {0xFF, 0xDA, 0, 2, 0x12, 0xFF, 0x00, 0xFF, 0xD0, 0x34};
    private static final int[] END = {0xFF, 0xD9};

    @Test
    void segments_areLimited() {
        assertThat(bounded(jpeg(JpegSegments.MAX_SEGMENTS - 1, 1))).isTrue();
        assertThat(bounded(jpeg(JpegSegments.MAX_SEGMENTS, 1))).isFalse();
    }

    @Test
    void scans_areLimited() {
        assertThat(bounded(jpeg(0, JpegSegments.MAX_SCANS))).isTrue();
        assertThat(bounded(jpeg(0, JpegSegments.MAX_SCANS + 1))).isFalse();
    }

    @Test // a stream of tables only comes first in some files and the decoder goes on behind its end
    void streamOfTablesInFront_hidesNothing() {
        byte[] picture = jpeg(JpegSegments.MAX_SEGMENTS + 1, 1);

        assertThat(bounded(join(START, APP1, END, unsigned(picture)))).isFalse();
    }

    @Test // what follows the picture (a phone's motion photo) is never decoded
    void contentBehindThePicture_doesNotCount() {
        byte[] trailing = jpeg(JpegSegments.MAX_SEGMENTS + 1, 1);

        assertThat(bounded(join(unsigned(jpeg(1, 1)), unsigned(trailing)))).isTrue();
    }

    @Test
    void impossibleLength_isRefused() {
        assertThat(bounded(join(START, new int[] {0xFF, 0xE1, 0, 1}, SCAN, END))).isFalse();
    }

    @Test // the decoder reports a truncated file itself
    void truncatedContent_endsTheWalk() {
        assertThat(bounded(new byte[0])).isTrue();
        assertThat(bounded(join(START, new int[] {0xFF}))).isTrue();
        assertThat(bounded(join(START, new int[] {0xFF, 0xE1, 0}))).isTrue();
        assertThat(bounded(join(START, new int[] {0xFF, 0xE1, 0x7F, 0xFF, 1}))).isTrue();
    }

    @Test // fill bytes in front of a marker and stray bytes are skipped like the decoder does
    void fillBytes_areSkipped() {
        JpegSegments segments = new JpegSegments(join(START, new int[] {0x00, 0xFF, 0xFF, 0xFF, 0xE1, 0, 3, 7}, END));

        assertThat(segments.next()).isEqualTo(new Segment(0xD8, 2, 2));
        assertThat(segments.next()).isEqualTo(new Segment(JpegSegments.APP1, 9, 10));
        assertThat(segments.next()).isEqualTo(new Segment(JpegSegments.END_OF_IMAGE, 12, 12));
        assertThat(segments.next()).isNull();
    }

    @Test // FM-L-2: the size comes from the frame header, height before width
    void structure_namesTheSize() {
        assertThat(JpegSegments.structureOf(join(START, frame(0xC0, 1), scan(1), END)))
                .isEqualTo(new Structure(true, new Size(0x0304, 0x0102), false));
    }

    @Test // FM-L-2: the decoder decides at the first scan whether it keeps the whole picture in memory
    void multiScan_isWhatTheDecoderKeepsInMemory() {
        assertThat(isMultiScan(frame(0xC0, 3), scan(3))).as("one scan of everything").isFalse();
        assertThat(isMultiScan(frame(0xC0, 3), scan(3), scan(3))).as("two scans").isTrue();
        assertThat(isMultiScan(frame(0xC0, 3), scan(1))).as("one scan, components missing").isTrue();
        assertThat(isMultiScan(frame(0xC2, 3), scan(3))).as("progressive, one scan").isTrue();
        assertThat(isMultiScan(frame(0xCA, 3), scan(3))).as("progressive, arithmetic, one scan").isTrue();
        assertThat(isMultiScan(frame(0xC0, 3), new int[] {0xFF, 0xDA, 0, 2})).as("scan without content").isTrue();
    }

    @Test // FM-L-2: a second frame header (the decoder fails there) can only raise the size, wherever it stands
    void secondFrame_neverLowersTheSize() {
        int[] small = {0xFF, 0xC0, 0, 11, 8, 0, 1, 0, 1, 1, 1, 0x11, 0};
        Size large = new Size(0x0304, 0x0102);

        assertThat(JpegSegments.structureOf(join(START, frame(0xC0, 1), scan(1), small, END)).size()).isEqualTo(large);
        assertThat(JpegSegments.structureOf(join(START, small, scan(1), frame(0xC0, 1), END)).size()).isEqualTo(large);
    }

    @Test // tables are no frame header, and a truncated header has no size (the decoder refuses it)
    void structure_withoutReadableFrame_hasNoSize() {
        int[] tables = {0xFF, 0xC4, 0, 7, 8, 1, 1, 1, 1};

        assertThat(JpegSegments.structureOf(join(START, tables, SCAN, END)).size()).isEqualTo(new Size(0, 0));
        assertThat(JpegSegments.structureOf(join(START, new int[] {0xFF, 0xC2, 0, 11, 8, 1})).size())
                .isEqualTo(new Size(0, 0));
    }

    private static boolean isMultiScan(int[]... parts) {
        return JpegSegments.structureOf(join(START, unsigned(join(parts)), END)).multiScan();
    }

    /** A frame header of 0x0304 × 0x0102 pixels. */
    private static int[] frame(int marker, int components) {
        int[] frame = new int[2 + 8 + 3 * components];
        int[] head = {0xFF, marker, 0, 8 + 3 * components, 8, 0x01, 0x02, 0x03, 0x04, components};
        System.arraycopy(head, 0, frame, 0, head.length);
        return frame;
    }

    private static int[] scan(int components) {
        int[] scan = new int[2 + 6 + 2 * components];
        int[] head = {0xFF, 0xDA, 0, 6 + 2 * components, components};
        System.arraycopy(head, 0, scan, 0, head.length);
        return scan;
    }

    private static boolean bounded(byte[] jpeg) {
        return JpegSegments.structureOf(jpeg).bounded();
    }

    private static byte[] jpeg(int segments, int scans) {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        content.writeBytes(join(START));
        for (int index = 0; index < segments; index++) {
            content.writeBytes(join(APP1));
        }
        for (int index = 0; index < scans; index++) {
            content.writeBytes(join(SCAN));
        }
        content.writeBytes(join(END));
        return content.toByteArray();
    }

    private static byte[] join(int[]... parts) {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        for (int[] part : parts) {
            for (int value : part) {
                content.write(value);
            }
        }
        return content.toByteArray();
    }

    private static int[] unsigned(byte[] content) {
        int[] values = new int[content.length];
        for (int index = 0; index < content.length; index++) {
            values[index] = content[index] & 0xFF;
        }
        return values;
    }
}
