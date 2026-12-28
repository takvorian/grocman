package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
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
 * an index or a dot or is written in another case, or when it comes as a field of a multipart form. A name the endpoint
 * does not declare is ignored when reading; a request that changes something is refused for it (400
 * {@code UNKNOWN_PARAMETER}), because a mistyped {@code preview} would book. An empty name makes the query unreadable.
 * Values are converted by {@link QueryValues}, objects are bound by {@link QueryParameterBinding}.
 */
@Component
public class QueryParameterCheck implements HandlerInterceptor, WebMvcConfigurer {

    private static final Set<String> READING = Set.of("GET", "HEAD", "OPTIONS");
    private static final Pattern WITHOUT_NAME = Pattern.compile("(?:^|&)=");

    private final Map<Method, QueryParameters> declared = new ConcurrentHashMap<>();

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws ServletException, IOException {
        // An error page or a continued answer has the parameters of the request that was checked already.
        if (request.getDispatcherType() == DispatcherType.REQUEST && handler instanceof HandlerMethod method) {
            QueryParameters parameters = declared.computeIfAbsent(method.getMethod(),
                    ignored -> QueryParameters.of(method));
            requireUsable(parameters, request);
        }
        return true;
    }

    private static void requireUsable(QueryParameters parameters, HttpServletRequest request)
            throws ServletException, IOException {
        requireNames(request.getQueryString());
        // Reading them also refuses what cannot be decoded and what the firewall rejects: 400 MALFORMED_REQUEST.
        Map<String, String[]> sent = request.getParameterMap();
        Set<String> formFields = formFields(request);
        List<FieldViolation> violations = new ArrayList<>(parameters.violations(sent, formFields));
        if (!READING.contains(request.getMethod())) {
            violations.addAll(parameters.unknown(sent.keySet(), formFields));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }

    /** Tomcat refuses {@code ?=1} as well, other containers read or skip it. */
    private static void requireNames(@Nullable String query) throws ServletRequestBindingException {
        if (query != null && WITHOUT_NAME.matcher(query).find()) {
            throw new ServletRequestBindingException("A query parameter without name");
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
