package de.tiktak.grocman.label.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;

import com.google.zxing.Result;
import com.google.zxing.ResultMetadataType;
import de.tiktak.grocman.masterdata.domain.ProductService;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The QR code of a product as picture (FM-QR-1, FM-QR-6), read back as a scanner does. */
class ProductQrCodeServiceTest {

    private static final int SCALE = ProductQrCodeService.PIXELS_PER_MODULE;
    private static final int QUIET = 4 * SCALE;

    private final ProductQrCodeService codes = new ProductQrCodeService(mock(ProductService.class));

    private static void assertCode(BufferedImage image, long id) throws Exception {
        Result result = PrintedSheets.decode(image);
        assertThat(result.getText()).isEqualTo("grocman:p:" + id);
        assertThat(result.getResultMetadata()).containsEntry(ResultMetadataType.ERROR_CORRECTION_LEVEL, "M");
        for (int along = 0; along < image.getWidth(); along++) {
            for (int depth = 0; depth < QUIET; depth++) {
                assertThat(image.getRGB(along, depth)).isEqualTo(Color.WHITE.getRGB());
                assertThat(image.getRGB(depth, along)).isEqualTo(Color.WHITE.getRGB());
                assertThat(image.getRGB(along, image.getHeight() - 1 - depth)).isEqualTo(Color.WHITE.getRGB());
                assertThat(image.getRGB(image.getWidth() - 1 - depth, along)).isEqualTo(Color.WHITE.getRGB());
            }
        }
        assertThat(image.getRGB(QUIET, QUIET)).as("the code starts right after the quiet zone")
                .isEqualTo(Color.BLACK.getRGB());
    }

    @ParameterizedTest // FM-QR-1, FM-QR-6: content, error correction M, quiet zone of 4 modules; also for long ids
    @ValueSource(longs = {1, 9999, 10_000, Long.MAX_VALUE})
    void png_canBeRead(long id) throws Exception {
        assertCode(ImageIO.read(new ByteArrayInputStream(codes.image(id, QrImageFormat.PNG))), id);
    }

    @ParameterizedTest // FM-QR-1, FM-QR-6: the same for the SVG, whose bars are painted here
    @ValueSource(longs = {1, 10_000, Long.MAX_VALUE})
    void svg_canBeRead(long id) throws Exception {
        String svg = new String(codes.image(id, QrImageFormat.SVG), StandardCharsets.UTF_8);
        Matcher box = Pattern.compile("viewBox=\"0 0 (\\d+) \\1\"").matcher(svg);
        assertThat(box.find()).isTrue();
        int size = Integer.parseInt(box.group(1)) * SCALE;
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, size, size);
        graphics.setColor(Color.BLACK);
        Matcher bar = Pattern.compile("M(\\d+) (\\d+)h(\\d+)v1h-\\3z").matcher(svg);
        while (bar.find()) {
            graphics.fillRect(Integer.parseInt(bar.group(1)) * SCALE, Integer.parseInt(bar.group(2)) * SCALE,
                    Integer.parseInt(bar.group(3)) * SCALE, SCALE);
        }
        graphics.dispose();
        assertCode(image, id);
    }

    @Test
    void textTooLongForAnyCode_isRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> new QrCode("x".repeat(3000)));
    }
}
