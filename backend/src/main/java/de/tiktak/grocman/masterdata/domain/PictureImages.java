package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.GrocmanException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.file.domain.FileTooLargeException;
import de.tiktak.grocman.file.domain.FileType;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.stereotype.Component;

/**
 * Turns an uploaded picture into a store logo (FM-L-2) or a product picture (FM-P-9): PNG, JPEG or GIF (the first
 * picture of an animation), read with the JDK's {@code javax.imageio}, scaled down to at most
 * {@link PictureUse#maxEdge()} px edge length keeping the aspect ratio (never scaled up), written as PNG or JPEG.
 *
 * <ul>
 *   <li>PNG for every logo and everything with transparent pixels, JPEG for product pictures without any
 *       ({@link PictureUse}). Writing a new file also drops all metadata of the upload (camera, location).</li>
 *   <li>SVG is refused: scripts in SVG would run in the browser (see the file module). WebP is refused because the
 *       JDK cannot decode it.</li>
 *   <li>Decompression bombs: the pixel size is read from the header and refused beyond {@value #MAX_SOURCE_EDGE} px
 *       per side or {@value #MAX_SOURCE_PIXELS} pixels before anything is decoded; large pictures are decoded with
 *       subsampling, so memory stays small whatever the upload.</li>
 *   <li>A small crafted JPEG can keep the decoder busy for minutes, so its segments and scans are limited before the
 *       decoder sees it ({@link JpegSegments}). PNG and GIF need no such limit: 10 MiB of tiny chunks or
 *       extension blocks are read in under a second.</li>
 *   <li>A JPEG in several scans (progressive, or a scan per colour component) may have at most
 *       {@value #MAX_MULTI_SCAN_PIXELS} pixels: the decoder keeps all its coefficients in memory outside the heap
 *       (about 6 bytes per pixel) and visits every pixel once per scan. One picture is processed at a time, whatever it
 *       becomes ({@link DecodingQueue}), so that parallel uploads do not multiply this or the decoded pictures.</li>
 *   <li>A JPEG's EXIF orientation (how phones store upright photos) is applied before scaling
 *       ({@link ExifOrientation}); the result shows the photo as it was taken, and the size limit applies to it.</li>
 *   <li>A damaged picture is a 400 {@code IMAGE_UNREADABLE} on the field {@code file}, never a 500; the decoder's
 *       warnings (a truncated JPEG) count as damage.</li>
 * </ul>
 */
@Component
public class PictureImages {

    /** Longest edge of an upload in pixels. */
    public static final int MAX_SOURCE_EDGE = 16_384;
    /** Most pixels of an upload. */
    public static final long MAX_SOURCE_PIXELS = 50_000_000L;
    /** Most pixels of a JPEG in several scans: about 75 MB of coefficients. */
    public static final long MAX_MULTI_SCAN_PIXELS = 12_500_000L;
    /** How long an upload waits for the pictures before it: several times the slowest single one. */
    static final Duration MAX_WAIT = Duration.ofSeconds(20);
    /** The formats a picture may be uploaded in, with their {@code javax.imageio} names. */
    private static final Map<FileType, String> READABLE = Map.of(FileType.PNG, "png", FileType.JPEG, "jpeg",
            FileType.GIF, "gif");
    private static final String ACCEPTED_TYPES = String.join(", ", FileType.PNG.mediaType(),
            FileType.JPEG.mediaType(), FileType.GIF.mediaType());
    private static final String PNG_FORMAT = "png";
    private static final String JPEG_FORMAT = "jpeg";
    /** Quality of stored photos: no visible loss at a tenth of the size of a PNG. */
    private static final float JPEG_QUALITY = 0.88f;
    /** Position and highest value of the alpha part of an ARGB pixel. */
    private static final int ALPHA_SHIFT = 24;
    private static final int OPAQUE = 0xFF;
    /** Decoding with subsampling leaves at least twice the target size for a smooth reduction. */
    private static final int DECODE_MARGIN = 2;

    private final DecodingQueue queue;
    private final Duration maxWait;

    public PictureImages() {
        this(new DecodingQueue(), MAX_WAIT);
    }

    PictureImages(DecodingQueue queue, Duration maxWait) {
        this.queue = queue;
        this.maxWait = maxWait;
    }

    /**
     * The picture to store for an upload.
     *
     * @throws FileTooLargeException 413 beyond {@link FileService#MAX_SIZE_BYTES}
     * @throws ValidationException 400 on field {@code file}: {@code FILE_EMPTY}, {@code FILE_TYPE_NOT_ALLOWED} (not
     *     PNG, JPEG or GIF), {@code IMAGE_TOO_LARGE}, {@code IMAGE_TOO_COMPLEX}, {@code IMAGE_UNREADABLE}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION} when too many
     *     uploads wait for the decoder already or others kept it busy for {@link #MAX_WAIT}: try again
     */
    public byte[] prepare(PictureUse use, byte[] upload) {
        if (upload.length > FileService.MAX_SIZE_BYTES) {
            throw new FileTooLargeException();
        }
        if (upload.length == 0) {
            throw invalidFile(ErrorCodes.FIELD_FILE_EMPTY);
        }
        FileType type = FileType.detect(upload).filter(READABLE::containsKey)
                .orElseThrow(() -> invalidFile(ErrorCodes.FIELD_FILE_TYPE_NOT_ALLOWED, ACCEPTED_TYPES));
        if (type == FileType.JPEG) {
            requireDecodable(JpegSegments.structureOf(upload));
        }
        int orientation = type == FileType.JPEG ? ExifOrientation.of(upload) : ExifOrientation.NORMAL;
        return queue.run(maxWait, () -> {
            Decoded decoded = decode(upload, READABLE.get(type), use.maxEdge());
            return encode(scale(upright(decoded, orientation), use.maxEdge()), use);
        });
    }

    /** The picture turned upright (EXIF orientation of photos), so that the size limit applies to what is shown. */
    private static Decoded upright(Decoded decoded, int orientation) {
        BufferedImage image = ExifOrientation.upright(decoded.image(), orientation);
        return ExifOrientation.swapsEdges(orientation) ? new Decoded(image, decoded.height(), decoded.width())
                : new Decoded(image, decoded.width(), decoded.height());
    }

    /** The picture as decoded (possibly subsampled) and the size of the original. */
    private record Decoded(BufferedImage image, int width, int height) {
    }

    private static Decoded decode(byte[] upload, String format, int maxEdge) {
        ImageReader reader = ImageIO.getImageReadersByFormatName(format).next();
        AtomicBoolean damaged = new AtomicBoolean();
        reader.addIIOReadWarningListener((source, warning) -> damaged.set(true));
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(upload))) {
            reader.setInput(input, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            requireDecodable(width, height);
            ImageReadParam param = reader.getDefaultReadParam();
            int step = Math.max(1, Math.max(width, height) / (DECODE_MARGIN * maxEdge));
            param.setSourceSubsampling(step, step, 0, 0);
            BufferedImage image = reader.read(0, param);
            if (damaged.get()) {
                throw invalidFile(ErrorCodes.FIELD_IMAGE_UNREADABLE);
            }
            return new Decoded(image, width, height);
        } catch (GrocmanException expected) {
            throw expected;
        } catch (IOException | RuntimeException damage) {
            // Decoders report damaged content with any runtime exception (index out of bounds, negative sizes, …).
            throw invalidFile(ErrorCodes.FIELD_IMAGE_UNREADABLE);
        } finally {
            reader.dispose();
        }
    }

    private static void requireDecodable(JpegSegments.Structure jpeg) {
        if (!jpeg.bounded()) {
            throw invalidFile(ErrorCodes.FIELD_IMAGE_UNREADABLE);
        }
        requireDecodable(jpeg.size().width(), jpeg.size().height());
        if (jpeg.multiScan() && jpeg.size().pixels() > MAX_MULTI_SCAN_PIXELS) {
            throw invalidFile(ErrorCodes.FIELD_IMAGE_TOO_COMPLEX);
        }
    }

    private static void requireDecodable(int width, int height) {
        if (width > MAX_SOURCE_EDGE || height > MAX_SOURCE_EDGE || (long) width * height > MAX_SOURCE_PIXELS) {
            throw invalidFile(ErrorCodes.FIELD_IMAGE_TOO_LARGE, MAX_SOURCE_EDGE, MAX_SOURCE_PIXELS);
        }
    }

    /**
     * Halves the picture while it is more than twice too large, then draws it at its final size, which is computed
     * from the original size (subsampling rounds).
     */
    private static BufferedImage scale(Decoded decoded, int maxEdge) {
        double factor = Math.min(1.0, (double) maxEdge / Math.max(decoded.width(), decoded.height()));
        int width = Math.max(1, (int) Math.round(decoded.width() * factor));
        int height = Math.max(1, (int) Math.round(decoded.height() * factor));
        BufferedImage current = decoded.image();
        while (current.getWidth() / 2 >= width && current.getHeight() / 2 >= height) {
            current = draw(current, current.getWidth() / 2, current.getHeight() / 2);
        }
        return draw(current, width, height);
    }

    /** A copy at the given size, with alpha when the source has it. */
    private static BufferedImage draw(BufferedImage source, int width, int height) {
        int type = source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage target = new BufferedImage(width, height, type);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static byte[] encode(BufferedImage image, PictureUse use) {
        boolean jpeg = use.isPhoto() && isOpaque(image);
        ImageWriter writer = ImageIO.getImageWritersByFormatName(jpeg ? JPEG_FORMAT : PNG_FORMAT).next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        if (jpeg) {
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(JPEG_QUALITY);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(output);
            writer.write(null, new IIOImage(jpeg ? withoutAlpha(image) : image, null, null), param);
        } catch (IOException impossible) {
            throw new UncheckedIOException("Writing to memory failed", impossible);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    /** Whether every pixel is opaque; many PNGs (screenshots, exports) carry an alpha channel without using it. */
    private static boolean isOpaque(BufferedImage image) {
        if (!image.getColorModel().hasAlpha()) {
            return true;
        }
        int[] row = new int[image.getWidth()];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, row.length, 1, row, 0, row.length);
            if (Arrays.stream(row).anyMatch(pixel -> pixel >>> ALPHA_SHIFT != OPAQUE)) {
                return false;
            }
        }
        return true;
    }

    /** The JPEG writer refuses pictures with an alpha channel. */
    private static BufferedImage withoutAlpha(BufferedImage opaque) {
        if (!opaque.getColorModel().hasAlpha()) {
            return opaque;
        }
        BufferedImage copy = new BufferedImage(opaque.getWidth(), opaque.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = copy.createGraphics();
        try {
            graphics.drawImage(opaque, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return copy;
    }

    private static ValidationException invalidFile(String code, Object... args) {
        return new ValidationException(new FieldViolation(FileService.FILE_FIELD, code, args));
    }
}
