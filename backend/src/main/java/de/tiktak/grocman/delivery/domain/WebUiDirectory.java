package de.tiktak.grocman.delivery.domain;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * E3: the directory of the built web UI ({@code GROCMAN_WEB_DIR}), checked once at start. It is used only when it is
 * an existing directory with an {@code index.html} and not the root of a file system; otherwise the web UI is switched
 * off (every path of it answers 404) with one warning naming the setting. A blank setting is the normal case of a
 * backend without web UI and is not warned about. The directory is kept as its real path (links resolved), and a file
 * is delivered only when its real path lies inside it ({@link #contains}), so that a link cannot publish anything else.
 */
@Service
public class WebUiDirectory {

    static final String SETTING = "grocman.delivery.web-directory (GROCMAN_WEB_DIR)";
    private static final Logger LOG = LoggerFactory.getLogger(WebUiDirectory.class);

    private final @Nullable Path realPath;

    public WebUiDirectory(DeliverySettings settings) {
        this.realPath = validated(settings.webDirectory());
    }

    /** The real path of the web UI's directory; empty when there is no usable web UI. */
    public Optional<Path> realPath() {
        return Optional.ofNullable(realPath);
    }

    /** Whether the file's real path lies inside the web UI's directory; {@code false} without web UI. */
    public boolean contains(Path file) {
        if (realPath == null) {
            return false;
        }
        try {
            return file.toRealPath().startsWith(realPath);
        } catch (IOException unreadable) {
            return false;
        }
    }

    private static @Nullable Path validated(@Nullable String configured) {
        if (!StringUtils.hasText(configured)) {
            LOG.info("No web UI configured ({}): only the API is served", SETTING);
            return null;
        }
        Path real;
        try {
            real = Path.of(configured).toRealPath();
        } catch (IOException | InvalidPathException missing) {
            return switchedOff(configured, "it does not exist or cannot be read");
        }
        if (!Files.isDirectory(real)) {
            return switchedOff(configured, "it is not a directory");
        }
        if (real.getParent() == null) {
            return switchedOff(configured, "it is the root of a file system");
        }
        if (!Files.isRegularFile(real.resolve(WebDelivery.INDEX_FILE))) {
            return switchedOff(configured, "it has no " + WebDelivery.INDEX_FILE);
        }
        LOG.info("Web UI served from {}", real);
        return real;
    }

    private static @Nullable Path switchedOff(String configured, String reason) {
        LOG.warn("Web UI switched off: {} is '{}', but {}", SETTING, configured, reason);
        return null;
    }
}
