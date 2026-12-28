package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.ProblemResponse;
import de.tiktak.grocman.common.error.ProblemResponseFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Denials of method security ({@code @RequiresPermission}, {@code @AuthenticatedEndpoint}) happen inside Spring MVC:
 * rendered here like the denials of the filter chain, before the catch-all of {@code GlobalExceptionHandler} turns
 * them into 500.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityExceptionHandler {

    private final SecurityProblems securityProblems;
    private final ProblemResponseFactory problems;

    public SecurityExceptionHandler(SecurityProblems securityProblems, ProblemResponseFactory problems) {
        this.securityProblems = securityProblems;
        this.problems = problems;
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return securityProblems.problemFor(ex, request.getRequestURI());
    }

    /** A parameter or header the firewall rejects when it is read; the filter chain answers the same. */
    @ExceptionHandler(RequestRejectedException.class)
    ResponseEntity<ProblemResponse> handleRejected(HttpServletRequest request) {
        RejectedRequests.log();
        return problems.problem(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST, List.of(),
                request.getRequestURI());
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemResponse> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        return problems.problem(HttpStatus.UNAUTHORIZED, ErrorCodes.UNAUTHENTICATED, List.of(),
                request.getRequestURI());
    }
}
