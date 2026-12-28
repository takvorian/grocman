package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;

/**
 * The query parameters one controller method declares, as {@code @RequestParam} or as component of a
 * {@code @ParameterObject} record, and the form in which a request may send them (see {@link QueryParameterCheck}).
 */
final class QueryParameters {

    private static final ParameterNameDiscoverer NAMES = new DefaultParameterNameDiscoverer();
    private static final String SEPARATOR = ",";
    /** What Spring's data binding would read as a path into the parameter: {@code status[0]}, {@code status.x}. */
    private static final Pattern PATH = Pattern.compile("[\\[.]");

    /** Name to whether it takes several values, in the order of their declaration. */
    private final Map<String, Boolean> declared = new LinkedHashMap<>();

    private QueryParameters() {
    }

    static QueryParameters of(HandlerMethod handler) {
        QueryParameters parameters = new QueryParameters();
        for (MethodParameter parameter : handler.getMethodParameters()) {
            if (parameter.hasParameterAnnotation(ParameterObject.class)) {
                parameters.addComponents(parameter.getParameterType());
            } else if (isQueryParameter(parameter)) {
                parameters.add(nameOf(parameter), parameter.getParameterType());
            }
        }
        return parameters;
    }

    Set<String> names() {
        return declared.keySet();
    }

    /**
     * One {@code INVALID} per parameter sent in a form that is not read.
     *
     * @param sent the parameters of the request
     * @param formFields names of the fields of a multipart form, which are no query parameters
     */
    List<FieldViolation> violations(Map<String, String[]> sent, Set<String> formFields) {
        Set<String> withPath = sent.keySet().stream().map(QueryParameters::beforePath)
                .collect(Collectors.toSet());
        return declared.entrySet().stream()
                .filter(parameter -> withPath.contains(parameter.getKey()) || formFields.contains(parameter.getKey())
                        || !isUsable(sent.get(parameter.getKey()), parameter.getValue(),
                                parameter.getKey().equals(Paging.SORT)))
                .map(parameter -> new FieldViolation(parameter.getKey(), ErrorCodes.FIELD_INVALID))
                .toList();
    }

    private void addComponents(Class<?> queryObject) {
        if (!queryObject.isRecord()) {
            throw new IllegalStateException("A @ParameterObject must be a record: " + queryObject.getName());
        }
        for (RecordComponent component : queryObject.getRecordComponents()) {
            add(component.getName(), component.getType());
        }
    }

    private void add(String name, Class<?> type) {
        declared.put(name, Collection.class.isAssignableFrom(type) || type.isArray());
    }

    private static boolean isQueryParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(RequestParam.class)
                && !MultipartFile.class.isAssignableFrom(parameter.getParameterType());
    }

    private static String nameOf(MethodParameter parameter) {
        String given = parameter.getParameterAnnotation(RequestParam.class).name();
        if (!given.isEmpty()) {
            return given;
        }
        parameter.initParameterNameDiscovery(NAMES);
        return parameter.getParameterName();
    }

    /** {@code status} for {@code status[0]} and {@code status.x}; empty for a name without path. */
    private static String beforePath(String name) {
        Matcher path = PATH.matcher(name);
        return path.find() ? name.substring(0, path.start()) : "";
    }

    /**
     * One value, or for a list one text with commas or the name repeated. Both at once is read for {@code sort} only,
     * whose values contain a comma ({@code name,desc}).
     */
    private static boolean isUsable(String @Nullable [] values, boolean several, boolean withCommas) {
        if (values == null) {
            return true;
        }
        if (!several) {
            return values.length == 1 && !isEmpty(values[0]);
        }
        boolean mixed = values.length > 1 && !withCommas
                && Arrays.stream(values).anyMatch(value -> value != null && value.contains(SEPARATOR));
        return !mixed && Arrays.stream(values).noneMatch(QueryParameters::hasEmptyElement);
    }

    private static boolean hasEmptyElement(@Nullable String value) {
        return value == null || Arrays.stream(value.split(SEPARATOR, -1)).anyMatch(QueryParameters::isEmpty);
    }

    /** {@code null} is what some containers make of a name without {@code =}. */
    private static boolean isEmpty(@Nullable String value) {
        return value == null || value.isBlank();
    }
}
