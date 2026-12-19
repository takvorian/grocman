package de.tiktak.grocman.testsupport;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Entity;
import org.jspecify.annotations.Nullable;

/** Test-only entity (table {@code test_file_holder}) with a foreign key to a stored file, like later modules. */
@Entity
public class TestFileHolder extends BaseEntity {

    private @Nullable Long fileId;

    protected TestFileHolder() {
    }

    public TestFileHolder(long fileId) {
        this.fileId = fileId;
    }

    public @Nullable Long getFileId() {
        return fileId;
    }

    public void clearFile() {
        this.fileId = null;
    }
}
