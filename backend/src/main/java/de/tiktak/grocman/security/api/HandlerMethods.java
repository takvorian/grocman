package de.tiktak.grocman.security.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

/**
 * Finds the controller method that will handle a request, already in the filter chain, so that its access annotation
 * can be checked there (Q-SEC-1). The lookup works on a copy of the request attributes and leaves the request as it
 * was.
 */
@Component
public class HandlerMethods {

    private final ObjectProvider<RequestMappingHandlerMapping> handlerMapping;

    public HandlerMethods(
            @Qualifier("requestMappingHandlerMapping") ObjectProvider<RequestMappingHandlerMapping> handlerMapping) {
        this.handlerMapping = handlerMapping;
    }

    /** The handler method; empty when no controller method matches (404, 405 and similar). */
    public Optional<HandlerMethod> find(HttpServletRequest request) {
        HttpServletRequest probe = new IsolatedAttributes(request);
        try {
            ServletRequestPathUtils.parseAndCache(probe);
            HandlerExecutionChain chain = handlerMapping.getObject().getHandler(probe);
            return chain != null && chain.getHandler() instanceof HandlerMethod method ? Optional.of(method)
                    : Optional.empty();
        } catch (Exception noHandler) {
            return Optional.empty();
        }
    }

    /** Request whose attribute changes stay in the wrapper. */
    private static final class IsolatedAttributes extends HttpServletRequestWrapper {

        private final Map<String, @Nullable Object> changed = new HashMap<>();

        IsolatedAttributes(HttpServletRequest request) {
            super(request);
        }

        @Override
        public @Nullable Object getAttribute(String name) {
            return changed.containsKey(name) ? changed.get(name) : super.getAttribute(name);
        }

        @Override
        public void setAttribute(String name, @Nullable Object value) {
            changed.put(name, value);
        }

        @Override
        public void removeAttribute(String name) {
            changed.put(name, null);
        }

        @Override
        public Enumeration<String> getAttributeNames() {
            Set<String> names = new HashSet<>(Collections.list(super.getAttributeNames()));
            changed.forEach((name, value) -> {
                if (value == null) {
                    names.remove(name);
                } else {
                    names.add(name);
                }
            });
            return Collections.enumeration(names);
        }
    }
}
