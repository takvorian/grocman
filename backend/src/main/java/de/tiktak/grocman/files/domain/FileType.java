package de.tiktak.grocman.files.domain;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The file types GrocMan accepts (API-C-10), recognised by their content (magic bytes), never by the name or the type
 * the client claims. Pictures (product pictures, logos), PDF, and audio as recorded by Android
 * ({@code MediaRecorder}: MPEG-4/AAC, Ogg/Opus) and by browsers ({@code MediaRecorder}: WebM/Opus in Chrome and
 * Firefox, MPEG-4 in Safari) or as commonly played (MP3, WAV) for the voice notes of the cooking milestone. Anything
 * else, in particular SVG, HTML and executables, is refused.
 */
public enum FileType {
    JPEG("image/jpeg", true, content -> startsWith(content, 0, 0xFF, 0xD8, 0xFF)),
    PNG("image/png", true, content -> startsWith(content, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)),
    GIF("image/gif", true, content -> startsWith(content, 0, "GIF87a") || startsWith(content, 0, "GIF89a")),
    WEBP("image/webp", true, content -> startsWith(content, 0, "RIFF") && startsWith(content, 8, "WEBP")),
    PDF("application/pdf", false, content -> startsWith(content, 0, "%PDF-")),
    MP4_AUDIO("audio/mp4", true, FileType::isIsoMediaWithAudioBrand),
    OGG_AUDIO("audio/ogg", true, content -> startsWith(content, 0, "OggS")),
    WEBM_AUDIO("audio/webm", true, FileType::isWebm),
    MPEG_AUDIO("audio/mpeg", true, FileType::isMpegAudio),
    WAV_AUDIO("audio/wav", true, content -> startsWith(content, 0, "RIFF") && startsWith(content, 8, "WAVE"));

    /** ISO base media brands of audio recordings: iTunes/Safari audio, generic MP4, Android's MPEG-4 output. */
    private static final Set<String> AUDIO_BRANDS = Set.of("M4A ", "M4B ", "mp41", "mp42", "isom", "iso2", "dash");
    private static final int BRAND_OFFSET = 8;
    private static final int BRAND_LENGTH = 4;
    /** WebM puts its doc type into the first EBML header; 64 bytes are plenty. */
    private static final int EBML_HEADER_SEARCH = 64;
    private static final byte[] WEBM_DOC_TYPE = "webm".getBytes(StandardCharsets.US_ASCII);
    private static final int MPEG_SYNC = 0xFF;
    private static final int MPEG_SYNC_MASK = 0xE0;
    private static final int MPEG_LAYER_MASK = 0x06;

    private final String mediaType;
    private final boolean inline;
    private final Predicate<byte[]> signature;

    FileType(String mediaType, boolean inline, Predicate<byte[]> signature) {
        this.mediaType = mediaType;
        this.inline = inline;
        this.signature = signature;
    }

    /** The type the content has, empty when it is none of the allowed ones. */
    public static Optional<FileType> detect(byte[] content) {
        return Arrays.stream(values()).filter(type -> type.signature.test(content)).findFirst();
    }

    /** The media type as served ({@code Content-Type}). */
    public String mediaType() {
        return mediaType;
    }

    /** Pictures and audio are shown in the browser; everything else is downloaded. */
    public boolean isInline() {
        return inline;
    }

    /** Whether a stored file of this media type is shown in the browser; unknown types are downloaded. */
    public static boolean isInlineMediaType(String mediaType) {
        return Arrays.stream(values()).anyMatch(type -> type.mediaType.equals(mediaType) && type.inline);
    }

    /** All media types, for messages. */
    public static String mediaTypes() {
        return String.join(", ", Arrays.stream(values()).map(FileType::mediaType).toList());
    }

    private static boolean isIsoMediaWithAudioBrand(byte[] content) {
        return startsWith(content, 4, "ftyp") && content.length >= BRAND_OFFSET + BRAND_LENGTH
                && AUDIO_BRANDS.contains(new String(content, BRAND_OFFSET, BRAND_LENGTH, StandardCharsets.US_ASCII));
    }

    private static boolean isWebm(byte[] content) {
        if (!startsWith(content, 0, 0x1A, 0x45, 0xDF, 0xA3)) {
            return false;
        }
        int end = Math.min(content.length, EBML_HEADER_SEARCH) - WEBM_DOC_TYPE.length;
        for (int offset = 0; offset <= end; offset++) {
            if (Arrays.equals(content, offset, offset + WEBM_DOC_TYPE.length, WEBM_DOC_TYPE, 0,
                    WEBM_DOC_TYPE.length)) {
                return true;
            }
        }
        return false;
    }

    /** ID3 tag, or an MPEG audio frame header (11 sync bits, layer I–III; AAC ADTS has layer 0 and is no MP3). */
    private static boolean isMpegAudio(byte[] content) {
        if (startsWith(content, 0, "ID3")) {
            return true;
        }
        return content.length >= 2 && (content[0] & 0xFF) == MPEG_SYNC
                && (content[1] & MPEG_SYNC_MASK) == MPEG_SYNC_MASK && (content[1] & MPEG_LAYER_MASK) != 0;
    }

    private static boolean startsWith(byte[] content, int offset, String ascii) {
        return startsWith(content, offset, ascii.chars().toArray());
    }

    private static boolean startsWith(byte[] content, int offset, int... expected) {
        if (content.length < offset + expected.length) {
            return false;
        }
        for (int index = 0; index < expected.length; index++) {
            if ((content[offset + index] & 0xFF) != expected[index]) {
                return false;
            }
        }
        return true;
    }
}
