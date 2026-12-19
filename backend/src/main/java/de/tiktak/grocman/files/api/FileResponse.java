package de.tiktak.grocman.files.api;

/**
 * Metadata of a stored file (API-C-10).
 *
 * @param id file number; other records refer to the file by it
 * @param name original file name without directories
 * @param contentType media type determined by the server from the content
 * @param size size in bytes
 * @param checksum SHA-256 of the content, lower-case hex; the download's {@code ETag}
 */
public record FileResponse(long id, String name, String contentType, long size, String checksum) {
}
