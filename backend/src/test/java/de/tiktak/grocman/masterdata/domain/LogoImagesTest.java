package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.file.domain.FileTooLargeException;
import de.tiktak.grocman.file.domain.SampleFiles;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** FM-L-2: logos are PNGs of at most 256 px edge length, made from PNG, JPEG or GIF. */
class LogoImagesTest {

    /** Fills almost a whole segment. */
    private static final int HIDDEN_SEGMENTS = 16_000;
    /** The decoder's time grows with the square of the segments: visiting those of three blocks takes about 10 s. */
    private static final int BLOCKS = 3;
    /** Most bytes of a segment behind its length field. */
    private static final int MAX_CONTENT = 0xFFFF - 2;
    private static final Duration QUICKLY = Duration.ofSeconds(2);

    private final LogoImages images = new LogoImages();

    @Test // FM-L-2: wide pictures are scaled to 256 px width, the aspect ratio kept, written as PNG
    void widePicture_isScaledToTheMaximumWidth() {
        BufferedImage logo = TestImages.read(images.toLogo(TestImages.jpeg(5000, 1000)));

        assertThat(logo.getWidth()).isEqualTo(LogoImages.MAX_EDGE);
        assertThat(logo.getHeight()).isEqualTo(51);
        assertThat((logo.getRGB(10, 25) >> 16) & 0xFF).isGreaterThan(200);
        assertThat(logo.getRGB(250, 25) & 0xFF).isGreaterThan(200);
    }

    @Test // FM-L-2: a picture exactly at the limit keeps its size; tiny pictures are never scaled up
    void smallPictures_keepTheirSize() {
        assertThat(TestImages.read(images.toLogo(TestImages.png(256, 10))).getWidth()).isEqualTo(256);
        BufferedImage dot = TestImages.read(images.toLogo(TestImages.png(1, 1)));
        assertThat(dot.getWidth()).isEqualTo(1);
        assertThat(dot.getHeight()).isEqualTo(1);
        BufferedImage line = TestImages.read(images.toLogo(TestImages.png(2000, 1)));
        assertThat(line.getWidth()).isEqualTo(LogoImages.MAX_EDGE);
        assertThat(line.getHeight()).isEqualTo(1);
    }

    @Test // FM-L-2: transparency of PNG survives scaling
    void transparency_isKept() {
        BufferedImage logo = TestImages.read(images.toLogo(TestImages.transparentPng(1000, 1000)));

        assertThat(logo.getColorModel().hasAlpha()).isTrue();
        assertThat(logo.getRGB(5, 5) >>> 24).isZero();
        assertThat(logo.getRGB(250, 5) >>> 24).isEqualTo(0xFF);
    }

    @Test // FM-L-2: the header's pixel size is checked before decoding
    void pixelLimits() {
        assertThat(code(() -> images.toLogo(TestImages.pngClaiming(LogoImages.MAX_SOURCE_EDGE + 1, 1))))
                .isEqualTo(ErrorCodes.FIELD_IMAGE_TOO_LARGE);
        assertThat(code(() -> images.toLogo(TestImages.pngClaiming(1, LogoImages.MAX_SOURCE_EDGE + 1))))
                .isEqualTo(ErrorCodes.FIELD_IMAGE_TOO_LARGE);
        assertThat(code(() -> images.toLogo(TestImages.pngClaiming(10_000, 10_000))))
                .isEqualTo(ErrorCodes.FIELD_IMAGE_TOO_LARGE);
    }

    @Test // FM-L-2: 167 KB of empty segments keep the JDK's decoder busy for a minute; refused before it sees them
    void jpegWithTooManySegments_isRefusedAtOnce() {
        images.toLogo(TestImages.jpeg(40, 20));
        byte[] crafted = TestImages.withSegments(TestImages.jpeg(40, 20), JpegSegments.APP1, new byte[0], 40_000);

        String code = assertTimeoutPreemptively(Duration.ofSeconds(2), () -> code(() -> images.toLogo(crafted)));

        assertThat(code).isEqualTo(ErrorCodes.FIELD_IMAGE_UNREADABLE);
    }

    @Test // FM-L-2: every scan of a progressive JPEG visits all pixels again, so a few KB of scans cost minutes
    void jpegWithTooManyScans_isRefusedAtOnce() {
        images.toLogo(TestImages.jpeg(40, 20));
        byte[] crafted = TestImages.progressiveJpeg(3000, 3000, 1000);

        String code = assertTimeoutPreemptively(Duration.ofSeconds(2), () -> code(() -> images.toLogo(crafted)));

        assertThat(code).isEqualTo(ErrorCodes.FIELD_IMAGE_UNREADABLE);
    }

    /**
     * FM-L-2: whatever marker is put in front of them, segments the decoder visits are counted: the walk over the
     * markers and the decoder agree about every code on whether its content is skipped. Visited, these segments take
     * the decoder many seconds; skipped, nothing.
     */
    @ParameterizedTest
    @MethodSource("markers")
    void segmentsBehindAnyMarker_areRefusedOrSkippedQuickly(int marker) {
        byte[] hidden = TestImages.emptySegments(JpegSegments.APP1, HIDDEN_SEGMENTS);
        byte[] crafted = TestImages.withTail(TestImages.jpeg(40, 20), TestImages.fullSegment(marker, hidden), BLOCKS);

        assertTimeoutPreemptively(QUICKLY, () -> outcome(crafted));
    }

    /**
     * FM-L-2: the other direction: what the decoder skips must not lead the walk astray. A false end of image or a
     * false length inside any marker's content does not hide the segments behind it.
     */
    @ParameterizedTest
    @MethodSource("markers")
    void falseMarkersBehindAnyMarker_hideNothing(int marker) {
        byte[] segments = TestImages.emptySegments(JpegSegments.APP1, HIDDEN_SEGMENTS);
        byte[] falseEnd = {(byte) 0xFF, (byte) JpegSegments.END_OF_IMAGE};
        byte[] falseLength = new byte[MAX_CONTENT];
        ByteBuffer.wrap(falseLength).putInt(MAX_CONTENT - 4, 0xFFE1FFFF);

        for (byte[] content : List.of(falseEnd, falseLength)) {
            byte[] block = TestImages.fullSegment(marker, content);
            byte[] tail = ByteBuffer.allocate(block.length + segments.length).put(block).put(segments).array();
            byte[] crafted = TestImages.withTail(TestImages.jpeg(40, 20), tail, BLOCKS);

            assertTimeoutPreemptively(QUICKLY, () -> outcome(crafted));
        }
    }

    static IntStream markers() {
        return IntStream.rangeClosed(0x01, 0xFE);
    }

    /**
     * FM-L-2: the decoder keeps a JPEG in several scans in memory as a whole, so it may have 12.5 megapixels, exactly;
     * a progressive one even with a single scan. A picture within the limits is decoded (and found damaged, as its data
     * is that of a small picture).
     */
    @Test
    void multiScanPixels_areLimited() {
        byte[] twoScans = TestImages.withTail(TestImages.jpeg(40, 20), TestImages.EMPTY_SCAN, 1);
        byte[] progressive = TestImages.firstScanOf(TestImages.progressiveJpeg(40, 20, 0));

        for (byte[] jpeg : List.of(twoScans, progressive)) {
            assertThat(claiming(jpeg, 5000, 2500)).isEqualTo(ErrorCodes.FIELD_IMAGE_UNREADABLE);
            assertThat(claiming(jpeg, 5000, 2501)).isEqualTo(ErrorCodes.FIELD_IMAGE_TOO_COMPLEX);
            assertThat(claiming(jpeg, 10_000, 5001)).isEqualTo(ErrorCodes.FIELD_IMAGE_TOO_LARGE);
        }
    }

    @Test // FM-L-2: a picture in one scan, as cameras write it, may have 50 megapixels
    void singleScanPixels_areLimitedLikeAnyPicture() {
        assertThat(claiming(TestImages.jpeg(40, 20), 10_000, 5000)).isEqualTo(ErrorCodes.FIELD_IMAGE_UNREADABLE);
        assertThat(claiming(TestImages.jpeg(40, 20), 10_000, 5001)).isEqualTo(ErrorCodes.FIELD_IMAGE_TOO_LARGE);
    }

    @Test // FM-L-2: pictures are decoded one at a time; an upload that waits too long is asked to try again
    void busyDecoder_refusesTheUploadAfterTheWait() throws Exception {
        DecodingQueue queue = new DecodingQueue();
        LogoImages impatient = new LogoImages(queue, Duration.ZERO);
        byte[] upload = TestImages.png(40, 20);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch end = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<Boolean> decoding = executor.submit(() -> queue.run(Duration.ZERO, () -> {
                started.countDown();
                return DecodingQueueTest.await(end);
            }));
            try {
                assertThat(DecodingQueueTest.await(started)).isTrue();
                assertThatThrownBy(() -> impatient.toLogo(upload)).isInstanceOfSatisfying(ConflictException.class,
                        busy -> assertThat(busy.getCode()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION));
            } finally {
                end.countDown();
            }
            assertThat(decoding.get()).isTrue();
        }
        assertThat(TestImages.read(impatient.toLogo(upload)).getWidth()).isEqualTo(40);
    }

    @Test // FM-L-2: progressive photos and photos with many segments are still accepted
    void ordinaryStructures_areAccepted() {
        assertThat(TestImages.read(images.toLogo(TestImages.progressiveJpeg(600, 300, 0))).getWidth())
                .isEqualTo(LogoImages.MAX_EDGE);
        assertThat(TestImages.read(images.toLogo(TestImages.withSegments(TestImages.jpeg(40, 20), JpegSegments.APP1,
                new byte[100], 200))).getWidth()).isEqualTo(40);
    }

    @Test // FM-L-2: PNG chunks and GIF extensions cost linear time: 10 MiB of them are read quickly without a limit
    void pngAndGifWithManyBlocks_areReadQuickly() {
        byte[] png = TestImages.pngWithChunks((FileService.MAX_SIZE_BYTES - 1000) / 12);
        byte[] gif = TestImages.gifWithExtensions((FileService.MAX_SIZE_BYTES - 1000) / 3);

        for (byte[] content : List.of(png, gif)) {
            byte[] logo = assertTimeoutPreemptively(Duration.ofSeconds(15), () -> images.toLogo(content));
            assertThat(TestImages.read(logo).getWidth()).isEqualTo(40);
        }
    }

    @Test // FM-L-2, E6: only PNG, JPEG and GIF; damaged content is a field error, never an unexpected one
    void unsupportedAndDamagedContent() {
        assertThat(code(() -> images.toLogo(SampleFiles.SVG))).isEqualTo(ErrorCodes.FIELD_FILE_TYPE_NOT_ALLOWED);
        assertThat(code(() -> images.toLogo(SampleFiles.WEBP))).isEqualTo(ErrorCodes.FIELD_FILE_TYPE_NOT_ALLOWED);
        assertThat(code(() -> images.toLogo(new byte[0]))).isEqualTo(ErrorCodes.FIELD_FILE_EMPTY);
        assertThat(code(() -> images.toLogo(TestImages.truncatedJpeg()))).isEqualTo(ErrorCodes.FIELD_IMAGE_UNREADABLE);
        assertThat(code(() -> images.toLogo(TestImages.damagedPng()))).isEqualTo(ErrorCodes.FIELD_IMAGE_UNREADABLE);
        assertThat(code(() -> images.toLogo(SampleFiles.JPEG))).isEqualTo(ErrorCodes.FIELD_IMAGE_UNREADABLE);
        assertThatThrownBy(() -> images.toLogo(new byte[FileService.MAX_SIZE_BYTES + 1]))
                .isInstanceOf(FileTooLargeException.class);
    }

    /** The code for {@code jpeg} when its header claims this size. */
    private String claiming(byte[] jpeg, int width, int height) {
        return code(() -> images.toLogo(TestImages.jpegClaiming(jpeg, width, height)));
    }

    /** The code of a refused picture, empty for an accepted one. */
    private String outcome(byte[] upload) {
        try {
            images.toLogo(upload);
            return "";
        } catch (ValidationException rejected) {
            return rejected.getViolations().getFirst().code();
        }
    }

    private static String code(Runnable call) {
        try {
            call.run();
        } catch (ValidationException rejected) {
            FieldViolation violation = rejected.getViolations().getFirst();
            assertThat(violation.field()).isEqualTo(FileService.FILE_FIELD);
            return violation.code();
        }
        throw new AssertionError("Not refused");
    }
}
