package de.tiktak.grocman.files.domain;

/**
 * A stored file with its content (API-C-10). The array is not copied (files go up to 10 MiB): do not change it.
 * {@code toString} omits the content.
 */
public record FileContent(FileMetadata metadata, byte[] content) {

    @Override
    public String toString() {
        return "FileContent[" + metadata + "]";
    }
}
