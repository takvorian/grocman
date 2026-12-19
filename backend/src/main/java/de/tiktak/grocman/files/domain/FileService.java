package de.tiktak.grocman.files.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.files.persistence.StoredFileRepository;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Binary files in the database (E6, API-C-10) for all modules: product pictures, logos, later voice notes.
 *
 * <ul>
 *   <li>A file is stored once and never changed; other records refer to it by its id. A module that references a
 *       file deletes it with {@link #delete(long)} when the reference goes away.</li>
 *   <li>At most {@value #MAX_SIZE_BYTES} bytes (10 MiB), not empty, and of one of the {@link FileType}s, determined
 *       from the content; the client's type and the file name do not count.</li>
 *   <li>Uploads that no record references (e.g. an abandoned dialog) are left behind; a later package cleans them
 *       up. Nothing here deletes them.</li>
 * </ul>
 */
@Service
public class FileService {

    /** Largest file in bytes: 10 MiB. Also the multipart limit of the upload ({@code files.config.FilesConfig}). */
    public static final int MAX_SIZE_BYTES = 10 * 1024 * 1024;
    /** Field of the file in the upload request and in field errors. */
    public static final String FILE_FIELD = "file";
    private static final String CHECKSUM_ALGORITHM = "SHA-256";

    private final StoredFileRepository repository;

    public FileService(StoredFileRepository repository) {
        this.repository = repository;
    }

    /**
     * Stores a file (upload, imports).
     *
     * @param name original file name; directories are removed, the rest must be a valid name
     *     ({@code UniqueNames.requireValidFreeName}, no control characters, at most
     *     {@value StoredFile#NAME_MAX_LENGTH} UTF-16 characters)
     * @throws FileTooLargeException 413 beyond {@value #MAX_SIZE_BYTES} bytes
     * @throws ValidationException 400 on field {@code file}: {@code FILE_EMPTY}, {@code FILE_TYPE_NOT_ALLOWED}, or a
     *     name error
     */
    @Transactional
    public FileMetadata store(String name, byte[] content) {
        if (content.length > MAX_SIZE_BYTES) {
            throw new FileTooLargeException();
        }
        if (content.length == 0) {
            throw new ValidationException(new FieldViolation(FILE_FIELD, ErrorCodes.FIELD_FILE_EMPTY));
        }
        FileType type = FileType.detect(content).orElseThrow(() -> new ValidationException(
                new FieldViolation(FILE_FIELD, ErrorCodes.FIELD_FILE_TYPE_NOT_ALLOWED, FileType.mediaTypes())));
        String fileName = fileName(name);
        StoredFile file = repository.save(new StoredFile(fileName, type.mediaType(), checksum(content), content));
        return toMetadata(file);
    }

    /** @throws NotFoundException 404 when there is no such file */
    @Transactional(readOnly = true)
    public FileMetadata metadata(long id) {
        return repository.findMetadata(id).orElseThrow(FileService::notFound);
    }

    /**
     * The content, read as a projection: no entity and therefore no second copy as Hibernate's dirty-checking snapshot.
     *
     * @throws NotFoundException 404 when there is no such file
     */
    @Transactional(readOnly = true)
    public FileContent content(long id) {
        FileMetadata metadata = metadata(id);
        return new FileContent(metadata, repository.findContent(id).orElseThrow(FileService::notFound));
    }

    @Transactional(readOnly = true)
    public boolean exists(long id) {
        return repository.existsById(id);
    }

    /**
     * Deletes the file; nothing happens when it does not exist (any more). The caller's pending changes (such as
     * clearing its foreign key to the file) are flushed first: the delete statement bypasses the persistence context,
     * which would otherwise write them after it and violate the foreign key.
     */
    @Transactional
    public void delete(long id) {
        repository.flush();
        repository.deleteWithoutLoading(id);
    }

    private static FileMetadata toMetadata(StoredFile file) {
        return new FileMetadata(file.getId(), file.getFileName(), file.getContentType(), file.getSizeBytes(),
                file.getChecksum());
    }

    private static String checksum(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(CHECKSUM_ALGORITHM).digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static NotFoundException notFound() {
        return new NotFoundException(ErrorCodes.NOT_FOUND);
    }

    /** The name without directories, trimmed and validated; control characters such as line breaks are refused. */
    private static String fileName(String name) {
        String withoutDirectories = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        UniqueNames.requireValidFreeName(FILE_FIELD, withoutDirectories, StoredFile.NAME_MAX_LENGTH);
        String display = UniqueNames.displayName(withoutDirectories);
        if (display.chars().anyMatch(Character::isISOControl)) {
            throw new ValidationException(new FieldViolation(FILE_FIELD, ErrorCodes.FIELD_NAME_INVALID_CHARACTER));
        }
        return display;
    }
}
