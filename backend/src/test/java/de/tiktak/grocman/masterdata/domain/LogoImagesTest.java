package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.file.domain.FileTooLargeException;
import de.tiktak.grocman.file.domain.SampleFiles;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

/** FM-L-2: logos are PNGs of at most 256 px edge length, made from PNG, JPEG or GIF. */
class LogoImagesTest {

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
