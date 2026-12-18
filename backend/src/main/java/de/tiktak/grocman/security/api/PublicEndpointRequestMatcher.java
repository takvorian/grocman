package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.PublicEndpoint;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Matches the routes of all controller methods marked {@link PublicEndpoint}, so that the filter chain lets them
 * through without sign-in (Q-SEC-1). Built on first use from the request mappings, i.e. after they are registered.
 */
@Component
public class PublicEndpointRequestMatcher implements RequestMatcher {

    private final ObjectProvider<RequestMappingHandlerMapping> handlerMapping;
    private volatile List<RequestMatcher> matchers;

    public PublicEndpointRequestMatcher(
            @Qualifier("requestMappingHandlerMapping") ObjectProvider<RequestMappingHandlerMapping> handlerMapping) {
        this.handlerMapping = handlerMapping;
    }

    @Override
    public boolean matches(HttpServletRequest request) {
        return matchers().stream().anyMatch(matcher -> matcher.matches(request));
    }

    private List<RequestMatcher> matchers() {
        List<RequestMatcher> result = matchers;
        if (result == null) {
            result = collect();
            matchers = result;
        }
        return result;
    }

    private List<RequestMatcher> collect() {
        List<RequestMatcher> result = new ArrayList<>();
        handlerMapping.getObject().getHandlerMethods().forEach((info, method) -> {
            if (isPublic(method)) {
                result.addAll(matchersFor(info));
            }
        });
        return List.copyOf(result);
    }

    static boolean isPublic(HandlerMethod method) {
        return method.hasMethodAnnotation(PublicEndpoint.class);
    }

    private static List<RequestMatcher> matchersFor(RequestMappingInfo info) {
        Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
        List<RequestMatcher> result = new ArrayList<>();
        for (String pattern : info.getPatternValues()) {
            if (methods.isEmpty()) {
                result.add(PathPatternRequestMatcher.withDefaults().matcher(pattern));
            }
            methods.forEach(method -> result.add(PathPatternRequestMatcher.withDefaults()
                    .matcher(HttpMethod.valueOf(method.name()), pattern)));
        }
        return result;
    }
}
