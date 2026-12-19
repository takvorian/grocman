package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.GrocmanException;
import java.io.Serial;
import org.springframework.http.HttpStatus;

/** 413 {@code PAYLOAD_TOO_LARGE}: the imported file exceeds {@value TextTransferService#MAX_IMPORT_BYTES} bytes. */
public class ImportTooLargeException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    public ImportTooLargeException() {
        super(HttpStatus.CONTENT_TOO_LARGE, ErrorCodes.PAYLOAD_TOO_LARGE);
    }
}
