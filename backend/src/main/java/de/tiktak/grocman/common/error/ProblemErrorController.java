package de.tiktak.grocman.common.error;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Error page for errors outside Spring MVC (filters, {@code sendError}, container errors): renders them as problem
 * details too, replacing Spring Boot's default error JSON (API-C-5).
 */
@Hidden
@RestController
public class ProblemErrorController implements ErrorController {

    private static final Logger LOG = LoggerFactory.getLogger(ProblemErrorController.class);

    private final ProblemResponseFactory problems;

    public ProblemErrorController(ProblemResponseFactory problems) {
        this.problems = problems;
    }

    @RequestMapping("${server.error.path:/error}")
    public ResponseEntity<ProblemResponse> error(HttpServletRequest request) {
        HttpStatusCode status = status(request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE));
        Object uri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        String instance = uri == null ? request.getRequestURI() : uri.toString();
        String code = ProblemResponseFactory.codeFor(status);
        if (ErrorCodes.INTERNAL_ERROR.equals(code)) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
            // Only real failures are logged as errors; a client calling /error directly must not flood the log.
            if (request.getAttribute(RequestDispatcher.ERROR_EXCEPTION) instanceof Throwable exception) {
                LOG.error("Unexpected error outside Spring MVC in {}", instance, exception);
            }
        }
        return problems.problem(status, code, List.of(), instance);
    }

    private static HttpStatusCode status(Object statusAttribute) {
        return statusAttribute instanceof Integer code && code >= 400 && code <= 599
                ? HttpStatusCode.valueOf(code)
                : HttpStatus.INTERNAL_SERVER_ERROR;
    }
}
