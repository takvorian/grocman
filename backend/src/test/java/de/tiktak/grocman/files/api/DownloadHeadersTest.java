package de.tiktak.grocman.files.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.files.domain.FileMetadata;
import org.junit.jupiter.api.Test;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;

/** API-C-10: headers of a download, in particular the encoding of the file name (RFC 6266, RFC 8187). */
class DownloadHeadersTest {

    private static final String CHECKSUM = "ab".repeat(32);

    @Test
    void picture_isInlineWithCachingAndProtection() {
        HttpHeaders headers = DownloadHeaders.forContent(metadata("photo.png", "image/png"));

        assertThat(headers.getETag()).isEqualTo("\"" + CHECKSUM + "\"");
        assertThat(headers.getCacheControl()).isEqualTo("max-age=31536000, private, immutable");
        assertThat(headers.getContentType()).hasToString("image/png");
        assertThat(headers.getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(headers.getFirst("Content-Security-Policy")).contains("default-src 'none'").contains("sandbox");
        assertThat(headers.getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .isEqualTo("inline; filename=\"photo.png\"; filename*=UTF-8''photo.png");
    }

    @Test
    void pdf_isAnAttachment() {
        assertThat(DownloadHeaders.contentDisposition(metadata("Rezept.pdf", "application/pdf")))
                .startsWith("attachment; ");
    }

    @Test
    void umlautsAndQuotes_areEncodedInBothNotations() {
        String header = DownloadHeaders.contentDisposition(metadata("Grüße \"Oma\" 100%.pdf", "application/pdf"));

        assertThat(header).isEqualTo("attachment; filename=\"Gr__e _Oma_ 100%.pdf\"; "
                + "filename*=UTF-8''Gr%C3%BC%C3%9Fe%20%22Oma%22%20100%25.pdf");
        ContentDisposition parsed = ContentDisposition.parse(header);
        assertThat(parsed.getFilename()).isEqualTo("Grüße \"Oma\" 100%.pdf");
    }

    @Test
    void lineBreaksAndSeparators_cannotBreakOutOfTheHeader() {
        String header = DownloadHeaders.contentDisposition(metadata("a\r\nSet-Cookie: x=1;b/..\\c.png", "image/png"));

        assertThat(header).doesNotContain("\r").doesNotContain("\n").doesNotContain("/").doesNotContain("\\");
        assertThat(header).isEqualTo("inline; filename=\"a__Set-Cookie: x=1;b_.._c.png\"; "
                + "filename*=UTF-8''a%0D%0ASet-Cookie%3A%20x%3D1%3Bb_.._c.png");
    }

    @Test
    void charactersOutsideTheBasicPlane_areEncoded() {
        assertThat(DownloadHeaders.contentDisposition(metadata("🍅.jpg", "image/jpeg")))
                .isEqualTo("inline; filename=\"_.jpg\"; filename*=UTF-8''%F0%9F%8D%85.jpg");
    }

    private static FileMetadata metadata(String name, String contentType) {
        return new FileMetadata(1L, name, contentType, 10L, CHECKSUM);
    }
}
