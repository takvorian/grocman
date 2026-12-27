package de.tiktak.grocman.common.api;

import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** The answer of an endpoint that exports a CSV file, written with {@code common.text.CsvFormat}. */
public final class CsvDownload {

    /** Media type in the API contract. */
    public static final String MEDIA_TYPE = "text/csv";
    private static final MediaType UTF_8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private CsvDownload() {
    }

    /** 200 with the file as download. */
    public static ResponseEntity<byte[]> of(String fileName, byte[] file) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(UTF_8);
        headers.setContentDisposition(ContentDisposition.attachment().filename(fileName).build());
        return ResponseEntity.ok().headers(headers).body(file);
    }
}
