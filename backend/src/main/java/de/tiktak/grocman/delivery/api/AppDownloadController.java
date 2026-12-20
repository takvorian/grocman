package de.tiktak.grocman.delivery.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.delivery.domain.AppPackageService;
import de.tiktak.grocman.delivery.domain.WebDelivery;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import io.swagger.v3.oas.annotations.Hidden;
import java.io.IOException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * W01.1, Q-SEC-1, E3: the app's APK for installing it from the sign-in page, without sign-in. Streamed from the file
 * inside the image; {@code ETag} and {@code Last-Modified} let a repeated download be answered with 304, and every
 * download revalidates, because a new image brings a new APK under the same address (private: a response may carry a
 * renewed session cookie). Not part of the API contract ({@code /api/v1}), hence hidden from the OpenAPI
 * description.
 */
@Hidden
@RestController
public class AppDownloadController {

    static final MediaType APK_MEDIA_TYPE = MediaType.parseMediaType("application/vnd.android.package-archive");
    private static final String NO_SNIFF = "nosniff";
    private static final String X_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";
    private static final int HEXADECIMAL = 16;

    private final AppPackageService packages;

    public AppDownloadController(AppPackageService packages) {
        this.packages = packages;
    }

    @GetMapping(WebDelivery.APP_DOWNLOAD_PATH)
    @PublicEndpoint
    public ResponseEntity<Resource> download() throws IOException {
        Resource apk = new FileSystemResource(packages.find()
                .orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND)));
        long lastModified = apk.lastModified();
        long size = apk.contentLength();
        return ResponseEntity.ok()
                .contentType(APK_MEDIA_TYPE)
                .contentLength(size)
                .eTag(entityTag(size, lastModified))
                .lastModified(lastModified)
                .cacheControl(CacheControl.noCache().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(WebDelivery.APP_FILE_NAME).build().toString())
                .header(X_CONTENT_TYPE_OPTIONS, NO_SNIFF)
                .body(apk);
    }

    /** Strong validator from size and modification time, as web servers derive it for static files. */
    static String entityTag(long size, long lastModified) {
        return "\"" + Long.toString(lastModified, HEXADECIMAL) + "-" + Long.toString(size, HEXADECIMAL) + "\"";
    }
}
