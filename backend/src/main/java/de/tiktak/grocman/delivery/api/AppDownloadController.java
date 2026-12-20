package de.tiktak.grocman.delivery.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.delivery.domain.AppPackageService;
import de.tiktak.grocman.delivery.domain.WebDelivery;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import io.swagger.v3.oas.annotations.Hidden;
import java.io.IOException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

/**
 * W01.1, Q-SEC-1, E3: the app's APK for installing it from the sign-in page, without sign-in. Streamed from the file
 * inside the image; {@code ETag} and {@code Last-Modified} let a repeated download be answered with 304, and every
 * download revalidates, because a new image brings a new APK under the same address (private: a response may carry a
 * renewed session cookie). Byte ranges are answered with 206; a range that cannot be served is 416 with
 * {@code Content-Range: bytes *}{@code /<size>} and no body, a range to be ignored gets the whole file
 * ({@link RangeRequest}). Not part
 * of the API contract ({@code /api/v1}), hence hidden from the OpenAPI description.
 */
@Hidden
@RestController
public class AppDownloadController {

    static final MediaType APK_MEDIA_TYPE = MediaType.parseMediaType("application/vnd.android.package-archive");
    private static final String NO_SNIFF = "nosniff";
    private static final String X_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";
    private static final int HEXADECIMAL = 16;
    private static final String UNSATISFIED_RANGE_PREFIX = "bytes */";

    private final AppPackageService packages;

    public AppDownloadController(AppPackageService packages) {
        this.packages = packages;
    }

    @GetMapping(WebDelivery.APP_DOWNLOAD_PATH)
    @PublicEndpoint
    public ResponseEntity<Resource> download(WebRequest request) throws IOException {
        Resource apk = new FileSystemResource(packages.find()
                .orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND)));
        long lastModified = apk.lastModified();
        long size = apk.contentLength();
        String entityTag = entityTag(size, lastModified);
        String range = request.getHeader(HttpHeaders.RANGE);
        // Preconditions come first (RFC 9110, 13.2.2): a 304 or 412 is answered by Spring as usual.
        RangeRequest.Answer answer = range == null || request.checkNotModified(entityTag, lastModified)
                ? RangeRequest.Answer.WHOLE_FILE
                : RangeRequest.answer(range, request.getHeader(HttpHeaders.IF_RANGE), entityTag, lastModified, apk);
        if (answer == RangeRequest.Answer.UNSATISFIABLE) {
            return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                    .header(HttpHeaders.CONTENT_RANGE, UNSATISFIED_RANGE_PREFIX + size)
                    .header(X_CONTENT_TYPE_OPTIONS, NO_SNIFF)
                    .build();
        }
        return ResponseEntity.ok()
                .contentType(APK_MEDIA_TYPE)
                .contentLength(size)
                .eTag(entityTag)
                .lastModified(lastModified)
                .cacheControl(CacheControl.noCache().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(WebDelivery.APP_FILE_NAME).build().toString())
                .header(X_CONTENT_TYPE_OPTIONS, NO_SNIFF)
                .body(answer == RangeRequest.Answer.IGNORED_RANGE ? wholeFileOnly(apk) : apk);
    }

    /**
     * The file as a body that Spring never cuts into ranges: it applies {@code Range} to every resource except an
     * {@link InputStreamResource}, which is opened only when the body is written.
     */
    private static Resource wholeFileOnly(Resource apk) {
        return new InputStreamResource(apk);
    }

    /** Strong validator from size and modification time, as web servers derive it for static files. */
    static String entityTag(long size, long lastModified) {
        return "\"" + Long.toString(lastModified, HEXADECIMAL) + "-" + Long.toString(size, HEXADECIMAL) + "\"";
    }
}
