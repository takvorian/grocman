package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.util.WebUtils;

/**
 * API-C-4, API-C-5: the one place that decides in which form a query parameter is read, for every endpoint, before
 * anything is bound. A parameter the endpoint declares is 400 {@code INVALID} on its name when it is empty (also only
 * white space, or an empty element of a list), when a single-valued one is sent more than once, when its name carries
 * an index or a dot, or when it comes as a field of a multipart form. Names the endpoint does not declare are ignored.
 * Values are converted by {@link QueryValues}, objects are bound by {@link QueryParameterBinding}.
 */
@Component
public class QueryParameterCheck implements HandlerInterceptor, WebMvcConfigurer {

    private final Map<Method, QueryParameters> declared = new ConcurrentHashMap<>();

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws ServletException, IOException {
        if (handler instanceof HandlerMethod method) {
            QueryParameters parameters = declared.computeIfAbsent(method.getMethod(),
                    ignored -> QueryParameters.of(method));
            if (!parameters.names().isEmpty()) {
                requireUsable(parameters, request);
            }
        }
        return true;
    }

    private static void requireUsable(QueryParameters parameters, HttpServletRequest request)
            throws ServletException, IOException {
        List<FieldViolation> violations = parameters.violations(sentParameters(request), formFields(request));
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }

    /** Tomcat refuses a query it cannot decode ({@code %zz}) only when the parameters are read. */
    private static Map<String, String[]> sentParameters(HttpServletRequest request)
            throws ServletRequestBindingException {
        try {
            return request.getParameterMap();
        } catch (IllegalStateException undecodable) {
            throw new ServletRequestBindingException("Unreadable query parameters", undecodable);
        }
    }

    private static Set<String> formFields(HttpServletRequest request) throws ServletException, IOException {
        if (WebUtils.getNativeRequest(request, MultipartHttpServletRequest.class) == null) {
            return Set.of();
        }
        return request.getParts().stream().filter(part -> part.getSubmittedFileName() == null).map(Part::getName)
                .collect(Collectors.toSet());
    }
}
