package de.tiktak.grocman.files.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.Length;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A binary file kept in the database so that one backup holds everything (E6, table {@code stored_file}). The name is
 * the original file name as uploaded, without directories; it is shown and offered for download, never used as a
 * path. The content type was determined by the server from the content ({@link FileType}). Files never change: a new
 * upload is a new row.
 *
 * <p>The content is mapped as long binary (no {@code @Lob}): {@code bytea} on PostgreSQL (a {@code @Lob} would be an
 * {@code oid} large object outside the table and outside {@code pg_dump} of the table), {@code LONGBLOB} on MariaDB,
 * {@code BLOB} on H2. Read metadata with the projection of the repository, which does not load the content.
 */
@Entity
public class StoredFile extends BaseEntity {

    /** Longest file name kept. */
    public static final int NAME_MAX_LENGTH = 255;
    private static final int CONTENT_TYPE_MAX_LENGTH = 100;
    private static final int CHECKSUM_LENGTH = 64;

    @Column(nullable = false, updatable = false, length = NAME_MAX_LENGTH)
    private String fileName;

    @Column(nullable = false, updatable = false, length = CONTENT_TYPE_MAX_LENGTH)
    private String contentType;

    @Column(nullable = false, updatable = false)
    private long sizeBytes;

    /** SHA-256 of the content, 64 lower-case hex digits. */
    @Column(nullable = false, updatable = false, length = CHECKSUM_LENGTH)
    private String checksum;

    /** {@code Length.LONG32}: without it Hibernate sizes the MariaDB type by the default length (TINYBLOB). */
    @JdbcTypeCode(SqlTypes.LONG32VARBINARY)
    @Column(nullable = false, updatable = false, length = Length.LONG32)
    private byte[] content;

    protected StoredFile() {
        // JPA
    }

    StoredFile(String fileName, String contentType, String checksum, byte[] content) {
        this.fileName = fileName;
        this.contentType = contentType;
        this.sizeBytes = content.length;
        this.checksum = checksum;
        this.content = content.clone();
    }

    public String getFileName() {
        return fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getChecksum() {
        return checksum;
    }

    byte[] getContent() {
        return content.clone();
    }
}
