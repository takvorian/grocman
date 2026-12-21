package de.tiktak.grocman.masterdata.domain;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;

/** Real pictures for logo tests (FM-L-2), generated with {@code javax.imageio}. */
public final class TestImages {

    /** Offset of the width in a PNG: signature (8), chunk length (4), chunk type "IHDR" (4). */
    private static final int PNG_WIDTH_OFFSET = 16;
    private static final int IHDR_TYPE_OFFSET = 12;
    private static final int IHDR_DATA_LENGTH = 13;

    private TestImages() {
    }

    /** An opaque picture: red left half, blue right half. */
    public static byte[] jpeg(int width, int height) {
        return write(halves(width, height, BufferedImage.TYPE_INT_RGB, Color.RED, Color.BLUE), "jpeg");
    }

    /** A PNG with a fully transparent left half and an opaque green right half. */
    public static byte[] transparentPng(int width, int height) {
        return write(halves(width, height, BufferedImage.TYPE_INT_ARGB, new Color(0, 0, 0, 0), Color.GREEN), "png");
    }

    /** An opaque PNG. */
    public static byte[] png(int width, int height) {
        return write(halves(width, height, BufferedImage.TYPE_INT_RGB, Color.RED, Color.BLUE), "png");
    }

    /** An opaque GIF. */
    public static byte[] gif(int width, int height) {
        return write(halves(width, height, BufferedImage.TYPE_INT_RGB, Color.RED, Color.BLUE), "gif");
    }

    /** A small PNG whose header claims {@code width} × {@code height} pixels (a decompression bomb's header). */
    public static byte[] pngClaiming(int width, int height) {
        byte[] content = png(1, 1);
        ByteBuffer.wrap(content).putInt(PNG_WIDTH_OFFSET, width).putInt(PNG_WIDTH_OFFSET + Integer.BYTES, height);
        CRC32 crc = new CRC32();
        crc.update(content, IHDR_TYPE_OFFSET, Integer.BYTES + IHDR_DATA_LENGTH);
        ByteBuffer.wrap(content).putInt(IHDR_TYPE_OFFSET + Integer.BYTES + IHDR_DATA_LENGTH, (int) crc.getValue());
        return content;
    }

    /** The first half of a JPEG: the decoder only warns about the premature end. */
    public static byte[] truncatedJpeg() {
        byte[] full = jpeg(400, 400);
        return Arrays.copyOf(full, full.length / 2);
    }

    /** A PNG signature followed by garbage. */
    public static byte[] damagedPng() {
        byte[] content = png(10, 10);
        Arrays.fill(content, PNG_WIDTH_OFFSET + 2 * Integer.BYTES, content.length, (byte) 0x5A);
        return content;
    }

    public static BufferedImage read(byte[] content) {
        try {
            return ImageIO.read(new ByteArrayInputStream(content));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static BufferedImage halves(int width, int height, int type, Color left, Color right) {
        BufferedImage image = new BufferedImage(width, height, type);
        Graphics2D graphics = image.createGraphics();
        graphics.setComposite(java.awt.AlphaComposite.Src);
        graphics.setColor(left);
        graphics.fillRect(0, 0, width / 2, height);
        graphics.setColor(right);
        graphics.fillRect(width / 2, 0, width - width / 2, height);
        graphics.dispose();
        return image;
    }

    private static byte[] write(BufferedImage image, String format) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(image, format, bytes)) {
                throw new IllegalStateException("No writer for " + format);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }
}
