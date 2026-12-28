package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.stereotype.Component;

/**
 * API-C-5: a request Spring Security's firewall rejects in the filter chain (a semicolon in the path, a control
 * character in the name of a parameter or in a header) is 400 {@code MALFORMED_REQUEST}, like one it rejects only when
 * a controller reads it ({@link SecurityExceptionHandler}). Spring's own handler leaves that to the error page, which
 * runs through the firewall again: a rejected {@code Authorization} or {@code Accept-Language} got a 400 without body.
 */
@Component
class RejectedRequests implements RequestRejectedHandler {

    private static final Logger LOG = LoggerFactory.getLogger(RejectedRequests.class);

    private final SecurityProblems problems;

    RejectedRequests(SecurityProblems problems) {
        this.problems = problems;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, RequestRejectedException rejected)
            throws IOException {
        log();
        problems.write(request, response, HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST);
    }

    /** Without the message of the exception, which repeats what the client sent (Q-NF-4). */
    static void log() {
        LOG.debug("The firewall rejected a request");
    }
}
