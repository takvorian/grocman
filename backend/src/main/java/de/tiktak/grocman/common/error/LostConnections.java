package de.tiktak.grocman.common.error;

import java.io.IOException;
import org.apache.catalina.connector.ClientAbortException;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import tools.jackson.core.JacksonException;

/**
 * Recognises that an answer could not be written because the client is gone, such as a browser that dropped the
 * request. Judged by the types of the causes only: the texts of the operating systems differ, also in language.
 */
final class LostConnections {

    private LostConnections() {
    }

    /**
     * An {@link IOException} counts only where writing itself failed: right below the exceptions of the converter and
     * of Jackson. One that a value ran into while it was turned into JSON arrives as an unchecked exception and stays an
     * error of the application.
     */
    static boolean isCauseOf(Exception ex) {
        if (!(ex instanceof HttpMessageNotWritableException)) {
            return ex instanceof AsyncRequestNotUsableException || ex instanceof ClientAbortException;
        }
        Throwable failure = ex.getCause();
        while (failure instanceof JacksonException) {
            failure = failure.getCause();
        }
        return failure instanceof IOException;
    }
}
