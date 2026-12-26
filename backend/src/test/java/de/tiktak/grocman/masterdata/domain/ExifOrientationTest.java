package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** FM-L-2: a phone photo's EXIF orientation is applied, so the logo shows the picture upright. */
class ExifOrientationTest {

    private static final int RASTER_WIDTH = 800;
    private static final int RASTER_HEIGHT = 400;
    private static final int INSET = 12;

    private final PictureImages images = new PictureImages();

    /**
     * FM-L-2: the raster is 800 × 400 with red, green / blue, white quadrants; the logo has the upright picture's size
     * and its corners (top left, top right, bottom left, bottom right) as the orientation says.
     */
    @ParameterizedTest(name = "FM-L-2 orientation {0}")
    @CsvSource({
        "1, true,  256, 128, RED,   GREEN, BLUE,  WHITE",
        "2, false, 256, 128, GREEN, RED,   WHITE, BLUE",
        "3, true,  256, 128, WHITE, BLUE,  GREEN, RED",
        "4, false, 256, 128, BLUE,  WHITE, RED,   GREEN",
        "5, true,  128, 256, RED,   BLUE,  GREEN, WHITE",
        "6, true,  128, 256, BLUE,  RED,   WHITE, GREEN",
        "6, false, 128, 256, BLUE,  RED,   WHITE, GREEN",
        "7, false, 128, 256, WHITE, GREEN, BLUE,  RED",
        "8, true,  128, 256, GREEN, WHITE, RED,   BLUE"})
    void orientation_isApplied(int orientation, boolean bigEndian, int width, int height, String topLeft,
            String topRight, String bottomLeft, String bottomRight) {
        byte[] photo = TestImages.withOrientation(TestImages.quadrantJpeg(RASTER_WIDTH, RASTER_HEIGHT), orientation,
                bigEndian);
        assertThat(ExifOrientation.of(photo)).isEqualTo(orientation);

        BufferedImage logo = TestImages.read(images.prepare(PictureUse.LOGO, photo));

        assertThat(logo.getWidth()).isEqualTo(width);
        assertThat(logo.getHeight()).isEqualTo(height);
        assertThat(List.of(colorAt(logo, INSET, INSET), colorAt(logo, width - INSET, INSET),
                colorAt(logo, INSET, height - INSET), colorAt(logo, width - INSET, height - INSET)))
                .containsExactly(topLeft, topRight, bottomLeft, bottomRight);
    }

    @Test // FM-L-2: the logo carries no metadata of the photo (no EXIF, no text chunks): only IHDR, IDAT, IEND
    void logo_hasNoMetadata() {
        byte[] logo = images.prepare(PictureUse.LOGO, TestImages.withOrientation(TestImages.quadrantJpeg(300, 200),
                ExifOrientation.ROTATED_90, false));

        assertThat(chunkTypes(logo)).containsOnly("IHDR", "IDAT", "IEND");
    }

    @Test // FM-L-2: a damaged EXIF segment counts as "upright" and the photo is still accepted
    void damagedExif_countsAsNormal() {
        byte[] raster = TestImages.quadrantJpeg(RASTER_WIDTH, RASTER_HEIGHT);
        byte[] truncated = TestImages.withExif(raster, new byte[] {'I', 'I', 42});
        byte[] lyingOffset = TestImages.withExif(raster, tiff(ByteOrder.LITTLE_ENDIAN, 0x7FFF_FFF0, 1));
        byte[] lyingCount = TestImages.withExif(raster, tiff(ByteOrder.BIG_ENDIAN, 8, 0xFFFF));

        for (byte[] photo : List.of(truncated, lyingOffset, lyingCount)) {
            assertThat(ExifOrientation.of(photo)).isEqualTo(ExifOrientation.NORMAL);
            BufferedImage logo = TestImages.read(images.prepare(PictureUse.LOGO, photo));
            assertThat(logo.getWidth()).isEqualTo(256);
            assertThat(colorAt(logo, INSET, INSET)).isEqualTo("RED");
        }
    }

    @Test // FM-L-2: whatever the bytes, the reader answers an orientation from 1 to 8 and never throws
    void unreadableOrientations_areNormal() {
        byte[] raster = TestImages.quadrantJpeg(40, 20);
        List<byte[]> cases = List.of(
                new byte[0],
                new byte[] {(byte) 0xFF},
                new byte[] {(byte) 0xFF, (byte) 0xD8},
                Arrays.copyOf(raster, 6),
                raster,
                TestImages.withOrientation(raster, 0, false),
                TestImages.withOrientation(raster, 9, true),
                TestImages.withExif(raster, new byte[] {'X', 'X', 42, 0, 0, 0, 0, 8}),
                TestImages.withExif(raster, new byte[] {'I', 'I', 43, 0, 8, 0, 0, 0}),
                TestImages.withExif(raster, new byte[0]),
                TestImages.withExif(raster, wrongType()),
                TestImages.withExif(raster, otherTag()),
                lengthZeroSegment(raster),
                notExif(raster));

        for (byte[] content : cases) {
            assertThat(ExifOrientation.of(content)).isEqualTo(ExifOrientation.NORMAL);
        }
        assertThat(ExifOrientation.upright(TestImages.read(raster), ExifOrientation.NORMAL).getWidth()).isEqualTo(40);
    }

    @Test // FM-L-2: phones write an XMP segment (APP1 as well) before or after the EXIF one; the orientation is found
    void exifBehindAnotherApp1Segment_isFound() {
        byte[] photo = TestImages.withOrientation(TestImages.quadrantJpeg(RASTER_WIDTH, RASTER_HEIGHT),
                ExifOrientation.ROTATED_90, true);
        byte[] xmp = "http://ns.adobe.com/xap/1.0/\0<x:xmpmeta/>".getBytes(StandardCharsets.US_ASCII);
        byte[] withXmp = TestImages.withSegments(photo, 0xE1, xmp, 1);

        assertThat(ExifOrientation.of(withXmp)).isEqualTo(ExifOrientation.ROTATED_90);
        assertThat(TestImages.read(images.prepare(PictureUse.LOGO, withXmp)).getHeight())
                .isEqualTo(PictureUse.LOGO.maxEdge());
    }

    @Test // FM-L-2: the orientation is exactly one value; another count makes the entry unreadable
    void orientationWithAnotherValueCount_isNormal() {
        byte[] photo = TestImages.withOrientation(TestImages.quadrantJpeg(40, 20), ExifOrientation.ROTATED_90, true);
        // SOI 2, APP1 marker and length 4, "Exif" 6, TIFF header 8, entry count 2, tag 2, type 2
        ByteBuffer count = ByteBuffer.wrap(photo).position(26).slice();
        assertThat(count.getInt(0)).isEqualTo(1);
        for (int wrong : new int[] {0, 2, -1}) {
            count.putInt(0, wrong);
            assertThat(ExifOrientation.of(photo)).isEqualTo(ExifOrientation.NORMAL);
        }
    }

    @Test // FM-L-2: turning keeps transparency
    void transparentPictures_turnWithAlpha() {
        BufferedImage turned = ExifOrientation.upright(TestImages.read(TestImages.transparentPng(4, 2)),
                ExifOrientation.ROTATED_90);

        assertThat(turned.getWidth()).isEqualTo(2);
        assertThat(turned.getHeight()).isEqualTo(4);
        assertThat(turned.getColorModel().hasAlpha()).isTrue();
        assertThat(turned.getRGB(0, 0) >>> 24).isZero();
        assertThat(turned.getRGB(0, 3) >>> 24).isEqualTo(0xFF);
    }

    /** A TIFF header pointing to its first directory at {@code directory}, which claims {@code entries} entries. */
    private static byte[] tiff(ByteOrder order, int directory, int entries) {
        ByteBuffer tiff = ByteBuffer.allocate(12).order(order);
        byte mark = order == ByteOrder.BIG_ENDIAN ? (byte) 'M' : (byte) 'I';
        return tiff.put(mark).put(mark).putShort((short) 42).putInt(directory).putShort((short) entries).array();
    }

    private static byte[] wrongType() {
        return ByteBuffer.allocate(26).order(ByteOrder.LITTLE_ENDIAN).put((byte) 'I').put((byte) 'I')
                .putShort((short) 42).putInt(8).putShort((short) 1).putShort((short) 0x0112).putShort((short) 4)
                .putInt(1).putInt(6).putInt(0).array();
    }

    private static byte[] otherTag() {
        return ByteBuffer.allocate(26).order(ByteOrder.LITTLE_ENDIAN).put((byte) 'I').put((byte) 'I')
                .putShort((short) 42).putInt(8).putShort((short) 1).putShort((short) 0x010F).putShort((short) 3)
                .putInt(1).putShort((short) 6).putShort((short) 0).putInt(0).array();
    }

    private static byte[] lengthZeroSegment(byte[] raster) {
        byte[] copy = raster.clone();
        copy[4] = 0;
        copy[5] = 0;
        return copy;
    }

    /** An APP1 segment of another kind (not EXIF, such as XMP). */
    private static byte[] notExif(byte[] raster) {
        byte[] app1 = TestImages.withExif(raster, new byte[0]);
        app1[6] = 'X';
        return app1;
    }

    private static String colorAt(BufferedImage image, int x, int y) {
        Color color = new Color(image.getRGB(Math.min(x, image.getWidth() - 1), Math.min(y, image.getHeight() - 1)));
        int red = color.getRed() > 128 ? 1 : 0;
        int green = color.getGreen() > 128 ? 1 : 0;
        int blue = color.getBlue() > 128 ? 1 : 0;
        return switch (red * 4 + green * 2 + blue) {
            case 4 -> "RED";
            case 2 -> "GREEN";
            case 1 -> "BLUE";
            case 7 -> "WHITE";
            default -> "OTHER " + color;
        };
    }

    private static List<String> chunkTypes(byte[] png) {
        ByteBuffer buffer = ByteBuffer.wrap(png);
        buffer.position(8);
        List<String> types = new ArrayList<>();
        while (buffer.remaining() >= 12) {
            int length = buffer.getInt();
            byte[] type = new byte[4];
            buffer.get(type);
            types.add(new String(type, StandardCharsets.US_ASCII));
            buffer.position(buffer.position() + length + 4);
        }
        return types;
    }
}
