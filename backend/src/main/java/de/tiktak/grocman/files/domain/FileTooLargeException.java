package de.tiktak.grocman.files.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.GrocmanException;
import java.io.Serial;
import org.springframework.http.HttpStatus;

/** 413 {@code PAYLOAD_TOO_LARGE}: the file exceeds {@link FileService#MAX_SIZE_BYTES}. */
public class FileTooLargeException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    public FileTooLargeException() {
        super(HttpStatus.CONTENT_TOO_LARGE, ErrorCodes.PAYLOAD_TOO_LARGE);
    }
}
