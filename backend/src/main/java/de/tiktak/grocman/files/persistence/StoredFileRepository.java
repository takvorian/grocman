package de.tiktak.grocman.files.persistence;

import de.tiktak.grocman.files.domain.FileMetadata;
import de.tiktak.grocman.files.domain.StoredFile;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Rows of {@code stored_file} (E6). Metadata queries are projections: they never load the content. */
public interface StoredFileRepository extends JpaRepository<StoredFile, Long> {

    @Query("select new de.tiktak.grocman.files.domain.FileMetadata(f.id, f.fileName, f.contentType, f.sizeBytes,"
            + " f.checksum) from StoredFile f where f.id = :id")
    Optional<FileMetadata> findMetadata(long id);

    /** Only the content of a file. */
    @Query("select f.content from StoredFile f where f.id = :id")
    Optional<byte[]> findContent(long id);

    /** Deletes without loading the content first; files are never changed, so there is no version to check. */
    @Modifying
    @Query("delete from StoredFile f where f.id = :id")
    int deleteWithoutLoading(long id);
}
