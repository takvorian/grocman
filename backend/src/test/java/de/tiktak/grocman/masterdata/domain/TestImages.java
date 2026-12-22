package de.tiktak.grocman.masterdata.domain;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Real pictures for logo tests (FM-L-2), generated with {@code javax.imageio}. */
public final class TestImages {

    /** Offset of the width in a PNG: signature (8), chunk length (4), chunk type "IHDR" (4). */
    private static final int PNG_WIDTH_OFFSET = 16;
    private static final int IHDR_TYPE_OFFSET = 12;
    private static final int IHDR_DATA_LENGTH = 13;

    /** Largest value of a JPEG segment's length field, which counts itself. */
    private static final int MAX_SEGMENT_LENGTH = 0xFFFF;

    /** A scan without data: one component, first AC coefficients, no refinement. */
    static final byte[] EMPTY_SCAN = {(byte) 0xFF, (byte) 0xDA, 0, 8, 1, 1, 0, 1, 5, 0};

    private TestImages() {
    }

    /** An opaque picture: red left half, blue right half. */
    public static byte[] jpeg(int width, int height) {
        return write(halves(width, height, BufferedImage.TYPE_INT_RGB, Color.RED, Color.BLUE), "jpeg");
    }

    /** An opaque JPEG with four quadrants: red top left, green top right, blue bottom left, white bottom right. */
    public static byte[] quadrantJpeg(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        Color[][] colors = {{Color.RED, Color.GREEN}, {Color.BLUE, Color.WHITE}};
        for (int row = 0; row < 2; row++) {
            for (int column = 0; column < 2; column++) {
                graphics.setColor(colors[row][column]);
                graphics.fillRect(column * width / 2, row * height / 2, width / 2, height / 2);
            }
        }
        graphics.dispose();
        return write(image, "jpeg");
    }

    /**
     * {@code jpeg} as a phone writes it: its JFIF segment replaced by an EXIF segment whose first directory holds the
     * orientation tag (big-endian TIFF when {@code bigEndian}, else little-endian).
     */
    public static byte[] withOrientation(byte[] jpeg, int orientation, boolean bigEndian) {
        ByteBuffer tiff = ByteBuffer.allocate(26).order(bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
        tiff.put(bigEndian ? (byte) 'M' : (byte) 'I').put(bigEndian ? (byte) 'M' : (byte) 'I').putShort((short) 42)
                .putInt(8).putShort((short) 1)
                .putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) orientation)
                .putShort((short) 0).putInt(0);
        return withExif(jpeg, tiff.array());
    }

    /** {@code jpeg} with {@code count} segments of this marker and content directly behind the start of the image. */
    public static byte[] withSegments(byte[] jpeg, int marker, byte[] content, int count) {
        ByteBuffer segment = ByteBuffer.allocate(4 + content.length).put((byte) 0xFF).put((byte) marker)
                .putShort((short) (2 + content.length)).put(content);
        return repeated(jpeg, 2, segment.array(), count);
    }

    /** A progressive JPEG (about ten scans) with {@code count} more scans that carry no data. */
    public static byte[] progressiveJpeg(int width, int height, int count) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(output);
            writer.write(null, new IIOImage(halves(width, height, BufferedImage.TYPE_INT_RGB, Color.RED, Color.BLUE),
                    null, null), param);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
        byte[] jpeg = bytes.toByteArray();
        return withTail(jpeg, EMPTY_SCAN, count);
    }

    /** {@code jpeg} without everything behind its first scan but the end of the image. */
    public static byte[] firstScanOf(byte[] jpeg) {
        JpegSegments segments = new JpegSegments(jpeg);
        while (segments.next().marker() != JpegSegments.START_OF_SCAN) {
            // up to the first scan
        }
        int end = segments.next().start() - 4;
        return ByteBuffer.allocate(end + 2).put(jpeg, 0, end).put(jpeg, jpeg.length - 2, 2).array();
    }

    /** A segment of the largest length with this marker: {@code content}, then zeros. */
    public static byte[] fullSegment(int marker, byte[] content) {
        return ByteBuffer.allocate(2 + MAX_SEGMENT_LENGTH).put((byte) 0xFF).put((byte) marker)
                .putShort((short) MAX_SEGMENT_LENGTH).put(content).array();
    }

    /** {@code count} segments without content. */
    public static byte[] emptySegments(int marker, int count) {
        return repeated(new byte[0], 0, new byte[] {(byte) 0xFF, (byte) marker, 0, 2}, count);
    }

    /** {@code jpeg} with {@code tail} {@code count} times between its picture data and its end of image. */
    public static byte[] withTail(byte[] jpeg, byte[] tail, int count) {
        return repeated(jpeg, jpeg.length - 2, tail, count);
    }

    /** {@code jpeg} whose frame header claims another size. */
    public static byte[] jpegClaiming(byte[] jpeg, int width, int height) {
        byte[] result = jpeg.clone();
        int at = 2;
        while ((result[at + 1] & 0xFF) != 0xC0 && (result[at + 1] & 0xFF) != 0xC2) {
            at += 2 + (((result[at + 2] & 0xFF) << 8) | (result[at + 3] & 0xFF));
        }
        ByteBuffer.wrap(result).putShort(at + 5, (short) height).putShort(at + 7, (short) width);
        return result;
    }

    /** A PNG with {@code count} empty text chunks before the picture data. */
    public static byte[] pngWithChunks(int count) {
        ByteBuffer chunk = ByteBuffer.allocate(12).putInt(0).put("tEXt".getBytes(StandardCharsets.US_ASCII));
        CRC32 crc = new CRC32();
        crc.update(chunk.array(), 4, 4);
        chunk.putInt((int) crc.getValue());
        return repeated(png(40, 20), 8 + 12 + IHDR_DATA_LENGTH, chunk.array(), count);
    }

    /** A GIF with {@code count} empty comment extensions before the picture. */
    public static byte[] gifWithExtensions(int count) {
        byte[] gif = gif(40, 20);
        int colours = (gif[10] & 0x80) == 0 ? 0 : 3 * (2 << (gif[10] & 7));
        return repeated(gif, 13 + colours, new byte[] {0x21, (byte) 0xFE, 0}, count);
    }

    private static byte[] repeated(byte[] content, int offset, byte[] piece, int count) {
        ByteBuffer result = ByteBuffer.allocate(content.length + piece.length * count).put(content, 0, offset);
        for (int index = 0; index < count; index++) {
            result.put(piece);
        }
        return result.put(content, offset, content.length - offset).array();
    }

    /** {@code jpeg} with its JFIF segment replaced by an APP1 segment of "Exif\0\0" and {@code tiff}. */
    public static byte[] withExif(byte[] jpeg, byte[] tiff) {
        byte[] exif = {'E', 'x', 'i', 'f', 0, 0};
        int app0Length = ((jpeg[4] & 0xFF) << 8) | (jpeg[5] & 0xFF);
        int rest = 2 + 2 + app0Length;
        ByteBuffer result = ByteBuffer.allocate(jpeg.length - rest + 2 + 4 + exif.length + tiff.length);
        result.put(jpeg, 0, 2).put((byte) 0xFF).put((byte) 0xE1).putShort((short) (2 + exif.length + tiff.length))
                .put(exif).put(tiff).put(jpeg, rest, jpeg.length - rest);
        return result.array();
    }

    /** A PNG with a fully transparent left half and an opaque green right half. */
    public static byte[] transparentPng(int width, int height) {
        return write(halves(width, height, BufferedImage.TYPE_INT_ARGB, new Color(0, 0, 0, 0), Color.GREEN), "png");
    }

    /** An opaque PNG that carries an alpha channel all the same, as screenshots do. */
    public static byte[] opaquePngWithAlpha(int width, int height) {
        return write(halves(width, height, BufferedImage.TYPE_INT_ARGB, Color.RED, Color.BLUE), "png");
    }

    /** A PNG that is opaque except for one pixel, the last one, which lets a little through. */
    public static byte[] pngWithOneTranslucentPixel(int width, int height) {
        BufferedImage image = halves(width, height, BufferedImage.TYPE_INT_ARGB, Color.RED, Color.BLUE);
        image.setRGB(width - 1, height - 1, 0xFE0000FF);
        return write(image, "png");
    }

    /** An opaque JPEG of one colour. */
    public static byte[] plainJpeg(int width, int height, Color color) {
        return write(halves(width, height, BufferedImage.TYPE_INT_RGB, color, color), "jpeg");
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
        graphics.setComposite(AlphaComposite.Src);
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
