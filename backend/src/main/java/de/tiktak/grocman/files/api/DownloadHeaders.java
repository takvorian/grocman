package de.tiktak.grocman.files.api;

import de.tiktak.grocman.files.domain.FileMetadata;
import de.tiktak.grocman.files.domain.FileType;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * Response headers of a file download (API-C-10): content type as stored, strong {@code ETag} from the checksum,
 * cached privately for a year as immutable (a file never changes, a new upload is a new id), no MIME sniffing, a
 * content security policy that keeps any content from running script in the application's origin, and a
 * {@code Content-Disposition} with a safely encoded file name (RFC 6266, RFC 8187).
 */
final class DownloadHeaders {

    static final String CONTENT_SECURITY_POLICY = "default-src 'none'; img-src 'self'; media-src 'self'; "
            + "style-src 'unsafe-inline'; sandbox";
    static final CacheControl CACHE_CONTROL = CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable();
    private static final String NO_SNIFF = "nosniff";
    private static final String INLINE = "inline";
    private static final String ATTACHMENT = "attachment";
    private static final char REPLACEMENT = '_';
    private static final String HEX_DIGITS = "0123456789ABCDEF";
    /** RFC 8187 attr-char besides letters and digits. */
    private static final String ATTR_CHAR_SYMBOLS = "!#$&+-.^_`|~";
    private static final char FIRST_PRINTABLE = 0x20;
    private static final char LAST_PRINTABLE = 0x7E;

    private DownloadHeaders() {
    }

    /** Headers of the response; Spring MVC answers 304 with them when {@code If-None-Match} matches the ETag. */
    static HttpHeaders forContent(FileMetadata metadata) {
        HttpHeaders headers = new HttpHeaders();
        headers.setETag(entityTag(metadata));
        headers.setCacheControl(CACHE_CONTROL);
        headers.setContentType(MediaType.parseMediaType(metadata.contentType()));
        headers.set(HttpHeaders.CONTENT_DISPOSITION, contentDisposition(metadata));
        headers.set("X-Content-Type-Options", NO_SNIFF);
        headers.set("Content-Security-Policy", CONTENT_SECURITY_POLICY);
        return headers;
    }

    static String entityTag(FileMetadata metadata) {
        return "\"" + metadata.checksum() + "\"";
    }

    /** {@code inline} for pictures and audio, {@code attachment} otherwise, with the name in both notations. */
    static String contentDisposition(FileMetadata metadata) {
        String type = FileType.isInlineMediaType(metadata.contentType()) ? INLINE : ATTACHMENT;
        return type + "; filename=\"" + asciiFallback(metadata.name()) + "\"; filename*=UTF-8''"
                + percentEncoded(metadata.name());
    }

    /** Printable ASCII only; quotes, backslashes, path separators and everything else become {@code _}. */
    static String asciiFallback(String name) {
        StringBuilder fallback = new StringBuilder();
        name.codePoints().forEach(codePoint -> fallback.append(isSafeAscii(codePoint) ? (char) codePoint
                : REPLACEMENT));
        return fallback.toString();
    }

    private static boolean isSafeAscii(int codePoint) {
        return codePoint >= FIRST_PRINTABLE && codePoint <= LAST_PRINTABLE && "\"\\/".indexOf(codePoint) < 0;
    }

    /** RFC 8187 value: UTF-8, every byte outside attr-char percent-encoded; path separators replaced first. */
    static String percentEncoded(String name) {
        StringBuilder encoded = new StringBuilder();
        for (byte value : name.replace('/', REPLACEMENT).replace('\\', REPLACEMENT).getBytes(StandardCharsets.UTF_8)) {
            int unsigned = value & 0xFF;
            if (isAttrChar(unsigned)) {
                encoded.append((char) unsigned);
            } else {
                encoded.append('%').append(HEX_DIGITS.charAt(unsigned >> 4)).append(HEX_DIGITS.charAt(unsigned & 0xF));
            }
        }
        return encoded.toString();
    }

    private static boolean isAttrChar(int value) {
        return value >= 'a' && value <= 'z' || value >= 'A' && value <= 'Z' || value >= '0' && value <= '9'
                || ATTR_CHAR_SYMBOLS.indexOf(value) >= 0;
    }
}
