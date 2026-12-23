package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.masterdata.domain.ProductService;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Service;

/**
 * The QR code of a product as picture (FM-QR-1, W04.8): built from the id at every call, never stored. Both formats
 * include the quiet zone.
 */
@Service
public class ProductQrCodeService {

    /** Pixels per module of the PNG: sharp enough to print, small enough to send. */
    static final int PIXELS_PER_MODULE = 10;
    private static final int BLACK = 0x000000;
    private static final int WHITE = 0xFFFFFF;

    private final ProductService products;

    ProductQrCodeService(ProductService products) {
        this.products = products;
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist */
    public byte[] image(long productId, QrImageFormat format) {
        products.requireExisting(productId);
        QrCode code = new QrCode(LabelCodes.ofProduct(productId));
        return format == QrImageFormat.SVG ? svg(code) : png(code);
    }

    private static int sizeWithQuietZone(QrCode code) {
        return code.size() + 2 * QrCode.QUIET_ZONE_MODULES;
    }

    private static byte[] svg(QrCode code) {
        int size = sizeWithQuietZone(code);
        String bars = code.bars().stream().map(bar -> "M%d %dh%dv1h-%dz".formatted(
                bar.column() + QrCode.QUIET_ZONE_MODULES, bar.row() + QrCode.QUIET_ZONE_MODULES, bar.length(),
                bar.length())).collect(Collectors.joining());
        return ("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 %1$d %1$d\" shape-rendering=\"crispEdges\">"
                + "<path fill=\"#fff\" d=\"M0 0h%1$dv%1$dH0z\"/><path fill=\"#000\" d=\"%2$s\"/></svg>")
                .formatted(size, bars).getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] png(QrCode code) {
        int pixels = sizeWithQuietZone(code) * PIXELS_PER_MODULE;
        BufferedImage image = new BufferedImage(pixels, pixels, BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < pixels; y++) {
            for (int x = 0; x < pixels; x++) {
                image.setRGB(x, y, isDark(code, x, y) ? BLACK : WHITE);
            }
        }
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", content);
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return content.toByteArray();
    }

    private static boolean isDark(QrCode code, int x, int y) {
        int column = x / PIXELS_PER_MODULE - QrCode.QUIET_ZONE_MODULES;
        int row = y / PIXELS_PER_MODULE - QrCode.QUIET_ZONE_MODULES;
        return column >= 0 && row >= 0 && column < code.size() && row < code.size() && code.isDark(column, row);
    }
}
