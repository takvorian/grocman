package de.tiktak.grocman.delivery.domain;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * The app's APK delivered at {@link WebDelivery#APP_DOWNLOAD_PATH} (E3, W01.1): a file inside the image, configured by
 * {@code GROCMAN_APK_FILE}. Looked up on every request, so that an image built without APK simply has none.
 */
@Service
public class AppPackageService {

    private final DeliverySettings settings;

    public AppPackageService(DeliverySettings settings) {
        this.settings = settings;
    }

    /** The APK file; empty when none is configured or the configured file does not exist or cannot be read. */
    public Optional<Path> find() {
        String configured = settings.apkFile();
        if (!StringUtils.hasText(configured)) {
            return Optional.empty();
        }
        Path file = Path.of(configured);
        return Files.isRegularFile(file) && Files.isReadable(file) ? Optional.of(file) : Optional.empty();
    }
}
