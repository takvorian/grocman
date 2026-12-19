package de.tiktak.grocman.files.domain;

/**
 * What is known about a stored file without its content (API-C-10).
 *
 * @param id the file number other records refer to
 * @param name original file name (without directories)
 * @param contentType media type determined from the content
 * @param size size in bytes
 * @param checksum SHA-256 of the content, lower-case hex; also the {@code ETag}
 */
public record FileMetadata(long id, String name, String contentType, long size, String checksum) {
}
