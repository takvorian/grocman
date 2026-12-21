package de.tiktak.grocman.delivery.domain;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where the files that the backend delivers besides the API are (E3): {@code grocman.delivery} in
 * {@code application.yaml}, set by {@code GROCMAN_WEB_DIR} and {@code GROCMAN_APK_FILE}. The image sets both
 * ({@code backend/Dockerfile}); without them (plain {@code bootRun}, tests) nothing is delivered and the paths answer
 * 404.
 *
 * @param webDirectory directory of the built web UI ({@code index.html}, {@code assets/}); blank: no web UI
 * @param apkFile the app's APK; blank or missing: the download answers 404
 */
@ConfigurationProperties("grocman.delivery")
public record DeliverySettings(@Nullable String webDirectory, @Nullable String apkFile) {
}
