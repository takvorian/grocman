package de.tiktak.grocman.masterdata.domain;

import java.awt.image.BufferedImage;

/**
 * The EXIF orientation of a JPEG (FM-L-2): phones store an upright photo as a landscape raster plus the tag
 * "Orientation" (0x0112) saying how to turn it. {@code javax.imageio} ignores the tag, so a logo made from such a photo
 * would lie on its side.
 *
 * <p>The reader walks the JPEG's segments up to the first APP1 segment with an {@code Exif} header and reads the tag
 * from the first image directory of its TIFF structure. Every offset and length is checked against the segment, so a
 * truncated or lying segment never throws: whatever cannot be read counts as {@link #NORMAL}.
 */
final class ExifOrientation {

    /** Upright already. */
    static final int NORMAL = 1;
    /** Mirrored left to right. */
    static final int MIRRORED = 2;
    /** Turned by 180°. */
    static final int ROTATED_180 = 3;
    /** Mirrored top to bottom. */
    static final int FLIPPED = 4;
    /** Mirrored along the diagonal from top left (width and height swap from here on). */
    static final int TRANSPOSED = 5;
    /** To be turned by 90° clockwise (an upright phone photo). */
    static final int ROTATED_90 = 6;
    /** Mirrored along the diagonal from top right. */
    static final int TRANSVERSE = 7;
    /** To be turned by 90° counter-clockwise. */
    static final int ROTATED_270 = 8;

    private static final int BYTE_MASK = 0xFF;
    private static final int MARKER = 0xFF;
    private static final int START_OF_IMAGE = 0xD8;
    private static final int START_OF_SCAN = 0xDA;
    private static final int END_OF_IMAGE = 0xD9;
    private static final int APP1 = 0xE1;
    /** Marker (2 bytes) and length (2 bytes) in front of a segment's content. */
    private static final int SEGMENT_HEADER = 4;
    /** The length field counts itself. */
    private static final int LENGTH_FIELD = 2;
    private static final byte[] EXIF_HEADER = {'E', 'x', 'i', 'f', 0, 0};
    private static final int LITTLE_ENDIAN = 0x4949;
    private static final int BIG_ENDIAN = 0x4D4D;
    private static final int TIFF_MAGIC = 42;
    private static final int TIFF_MAGIC_OFFSET = 2;
    private static final int FIRST_DIRECTORY_OFFSET = 4;
    private static final int DIRECTORY_COUNT_SIZE = 2;
    private static final int ENTRY_SIZE = 12;
    private static final int ENTRY_TYPE_OFFSET = 2;
    private static final int ENTRY_COUNT_OFFSET = 4;
    private static final int ENTRY_VALUE_OFFSET = 8;
    private static final int ORIENTATION_TAG = 0x0112;
    private static final int SHORT_TYPE = 3;

    private ExifOrientation() {
    }

    /** The orientation of a JPEG, 1 to 8; {@link #NORMAL} without (readable) tag. */
    static int of(byte[] jpeg) {
        if (unsigned(jpeg, 0) != MARKER || unsigned(jpeg, 1) != START_OF_IMAGE) {
            return NORMAL;
        }
        int offset = 2;
        while (offset + SEGMENT_HEADER <= jpeg.length && unsigned(jpeg, offset) == MARKER) {
            int marker = unsigned(jpeg, offset + 1);
            if (marker == START_OF_SCAN || marker == END_OF_IMAGE) {
                return NORMAL;
            }
            int length = (unsigned(jpeg, offset + 2) << Byte.SIZE) | unsigned(jpeg, offset + 3);
            if (length < LENGTH_FIELD) {
                return NORMAL;
            }
            int start = offset + SEGMENT_HEADER;
            int end = Math.min(offset + LENGTH_FIELD + length, jpeg.length);
            if (marker == APP1 && hasExifHeader(jpeg, start, end)) {
                return fromTiff(new Tiff(jpeg, start + EXIF_HEADER.length, end));
            }
            offset += LENGTH_FIELD + length;
        }
        return NORMAL;
    }

    /** {@code source} turned and mirrored as {@code orientation} says, so that it shows upright. */
    static BufferedImage upright(BufferedImage source, int orientation) {
        if (orientation == NORMAL) {
            return source;
        }
        int width = source.getWidth();
        int height = source.getHeight();
        boolean swapped = swapsEdges(orientation);
        int type = source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage target = new BufferedImage(swapped ? height : width, swapped ? width : height, type);
        for (int y = 0; y < target.getHeight(); y++) {
            for (int x = 0; x < target.getWidth(); x++) {
                int sourceX = switch (orientation) {
                    case MIRRORED, ROTATED_180 -> width - 1 - x;
                    case TRANSPOSED, ROTATED_90 -> y;
                    case TRANSVERSE, ROTATED_270 -> width - 1 - y;
                    default -> x;
                };
                int sourceY = switch (orientation) {
                    case ROTATED_180, FLIPPED -> height - 1 - y;
                    case TRANSPOSED, ROTATED_270 -> x;
                    case ROTATED_90, TRANSVERSE -> height - 1 - x;
                    default -> y;
                };
                target.setRGB(x, y, source.getRGB(sourceX, sourceY));
            }
        }
        return target;
    }

    /** Whether width and height of the upright picture are those of the raster swapped. */
    static boolean swapsEdges(int orientation) {
        return orientation >= TRANSPOSED;
    }

    private static boolean hasExifHeader(byte[] jpeg, int start, int end) {
        if (end - start < EXIF_HEADER.length) {
            return false;
        }
        for (int index = 0; index < EXIF_HEADER.length; index++) {
            if (jpeg[start + index] != EXIF_HEADER[index]) {
                return false;
            }
        }
        return true;
    }

    private static int fromTiff(Tiff tiff) {
        if (tiff.u16(TIFF_MAGIC_OFFSET) != TIFF_MAGIC) {
            return NORMAL;
        }
        long directory = tiff.u32(FIRST_DIRECTORY_OFFSET);
        if (directory < 0 || directory > tiff.length()) {
            return NORMAL;
        }
        int entries = tiff.u16((int) directory);
        for (int index = 0; index < entries; index++) {
            long entry = directory + DIRECTORY_COUNT_SIZE + (long) index * ENTRY_SIZE;
            if (entry + ENTRY_SIZE > tiff.length()) {
                return NORMAL;
            }
            int at = (int) entry;
            if (tiff.u16(at) == ORIENTATION_TAG) {
                return orientation(tiff, at);
            }
        }
        return NORMAL;
    }

    private static int orientation(Tiff tiff, int entry) {
        if (tiff.u16(entry + ENTRY_TYPE_OFFSET) != SHORT_TYPE || tiff.u32(entry + ENTRY_COUNT_OFFSET) != 1) {
            return NORMAL;
        }
        int value = tiff.u16(entry + ENTRY_VALUE_OFFSET);
        return value >= NORMAL && value <= ROTATED_270 ? value : NORMAL;
    }

    private static int unsigned(byte[] bytes, int index) {
        return index < bytes.length ? bytes[index] & BYTE_MASK : -1;
    }

    /** The TIFF structure inside the APP1 segment: offsets count from its start, reads past its end give -1. */
    private record Tiff(byte[] bytes, int start, int end) {

        int length() {
            return end - start;
        }

        boolean littleEndian() {
            return byteOrder() == LITTLE_ENDIAN;
        }

        boolean knownByteOrder() {
            int order = byteOrder();
            return order == LITTLE_ENDIAN || order == BIG_ENDIAN;
        }

        /** An unsigned 16-bit value at {@code offset}, -1 outside the structure or with an unknown byte order. */
        int u16(int offset) {
            if (!knownByteOrder() || offset < 0 || offset + Short.BYTES > length()) {
                return -1;
            }
            int first = bytes[start + offset] & BYTE_MASK;
            int second = bytes[start + offset + 1] & BYTE_MASK;
            return littleEndian() ? (second << Byte.SIZE) | first : (first << Byte.SIZE) | second;
        }

        /** An unsigned 32-bit value at {@code offset}, -1 where {@link #u16} would give -1. */
        long u32(int offset) {
            int first = u16(offset);
            int second = u16(offset + Short.BYTES);
            if (first < 0 || second < 0) {
                return -1;
            }
            return littleEndian() ? ((long) second << Short.SIZE) | first : ((long) first << Short.SIZE) | second;
        }

        /** The first two bytes: {@code II} (Intel, little-endian) or {@code MM} (Motorola, big-endian). */
        private int byteOrder() {
            if (length() < Short.BYTES) {
                return -1;
            }
            return ((bytes[start] & BYTE_MASK) << Byte.SIZE) | (bytes[start + 1] & BYTE_MASK);
        }
    }
}
