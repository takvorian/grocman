package de.tiktak.grocman.files.api;

import de.tiktak.grocman.files.domain.FileMetadata;
import org.springframework.stereotype.Component;

/** Maps {@link FileMetadata} to its response. */
@Component
public class FileMapper {

    public FileResponse toResponse(FileMetadata metadata) {
        return new FileResponse(metadata.id(), metadata.name(), metadata.contentType(), metadata.size(),
                metadata.checksum());
    }
}
