package de.tiktak.grocman.common.api;

import jakarta.servlet.ServletRequest;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.webmvc.autoconfigure.WebMvcRegistrations;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.ServletRequestDataBinder;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.annotation.InitBinderDataBinderFactory;
import org.springframework.web.method.support.InvocableHandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.ServletRequestDataBinderFactory;

/**
 * API-C-5: query objects ({@code @ParameterObject} records) are built from the query parameters alone. Spring MVC's
 * own binder also reads request headers and path variables of the same names ({@code Size: 1}, {@code Active: false}),
 * and it binds names with an index or a dot as paths into the finished record, which fails with a 500.
 * The binder also converts every {@code @RequestParam} and path variable, in the forms of {@link QueryValues}.
 */
@Component
public class QueryParameterBinding implements WebMvcRegistrations {

    @Override
    public RequestMappingHandlerAdapter getRequestMappingHandlerAdapter() {
        return new RequestMappingHandlerAdapter() {

            @Override
            protected InitBinderDataBinderFactory createDataBinderFactory(List<InvocableHandlerMethod> binderMethods) {
                return new ServletRequestDataBinderFactory(binderMethods, getWebBindingInitializer()) {

                    @Override
                    protected ServletRequestDataBinder createBinderInstance(@Nullable Object target, String name,
                            NativeWebRequest request) {
                        return new QueryObjectBinder(target, name);
                    }

                    @Override
                    public void initBinder(WebDataBinder binder, NativeWebRequest request) throws Exception {
                        QueryValues.registerEditors(binder);
                        super.initBinder(binder, request);
                    }
                };
            }
        };
    }

    /** Reads request parameters only, and only through the constructor of the record. */
    private static final class QueryObjectBinder extends ServletRequestDataBinder {

        QueryObjectBinder(@Nullable Object target, String name) {
            super(target, name);
            // Without Spring's markers, which would read "_active" and "!active" as other names of "active".
            setFieldMarkerPrefix(null);
            setFieldDefaultPrefix(null);
        }

        /** Every value passes here, a parameter as well as a component of a record: its type is known only now. */
        @Override
        public <T> @Nullable T convertIfNecessary(@Nullable Object value, @Nullable Class<T> type,
                @Nullable MethodParameter parameter) {
            QueryValues.registerEnumEditor(this, parameter);
            return super.convertIfNecessary(value, type, parameter);
        }

        @Override
        public void bind(ServletRequest request) {
            // Nothing is left to bind: the constructor has taken every component. A second safeguard: names with a path
            // of a known parameter are refused by QueryParameterCheck before, all others are not read.
        }
    }
}
