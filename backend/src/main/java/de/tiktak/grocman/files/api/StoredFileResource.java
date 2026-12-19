package de.tiktak.grocman.files.api;

import de.tiktak.grocman.files.domain.FileMetadata;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.AbstractResource;

/**
 * The content of a stored file, loaded only when Spring MVC writes the body: an answer 304 (ETag matched) never
 * reads the content from the database. Spring MVC serves byte ranges ({@code Range}, 206) of it on its own.
 */
final class StoredFileResource extends AbstractResource {

    private final FileMetadata metadata;
    private final Supplier<byte[]> content;
    /** Loaded once, also when Spring MVC writes several byte ranges. */
    private byte @Nullable [] loaded;

    StoredFileResource(FileMetadata metadata, Supplier<byte[]> content) {
        this.metadata = metadata;
        this.content = content;
    }

    /** Known from the metadata; the default would read the content to count it. */
    @Override
    public long contentLength() {
        return metadata.size();
    }

    /** The default would open the content to find out. */
    @Override
    public boolean exists() {
        return true;
    }

    @Override
    public InputStream getInputStream() {
        if (loaded == null) {
            loaded = content.get();
        }
        return new ByteArrayInputStream(loaded);
    }

    @Override
    public String getDescription() {
        return "stored file " + metadata.id();
    }
}
