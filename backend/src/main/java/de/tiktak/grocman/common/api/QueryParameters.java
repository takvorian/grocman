package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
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

    /** What an answer repeats of a name the client made up: short and harmless, anything else is {@value #UNNAMED}. */
    private static final Pattern REPEATABLE = Pattern.compile("[A-Za-z0-9_.\\[\\]-]{1,64}");
    private static final String UNNAMED = "query";
    private static final int MAX_UNKNOWN_REPORTED = 10;

    /** Name to whether it takes several values, in the order of their declaration. */
    private final Map<String, Boolean> declared = new LinkedHashMap<>();

    /** Parts of a multipart request that are read as files. */
    private final Set<String> files = new HashSet<>();

    private QueryParameters() {
    }

    static QueryParameters of(HandlerMethod handler) {
        QueryParameters parameters = new QueryParameters();
        for (MethodParameter parameter : handler.getMethodParameters()) {
            if (parameter.hasParameterAnnotation(ParameterObject.class)) {
                parameters.addComponents(parameter.getParameterType());
            } else if (isQueryParameter(parameter)) {
                parameters.add(nameOf(parameter), parameter.getParameterType());
            } else if (parameter.hasParameterAnnotation(RequestPart.class)) {
                parameters.files.add(parameter.getParameterAnnotation(RequestPart.class).name());
            }
        }
        return parameters;
    }

    /**
     * One {@code INVALID} per parameter sent in a form that is not read.
     *
     * @param sent the parameters of the request
     * @param formParts names of the parts of a multipart form, which are no query parameters
     */
    List<FieldViolation> violations(Map<String, String[]> sent, Set<String> formParts) {
        Set<String> misspelt = undeclared(sent.keySet(), formParts).map(this::meant)
                .flatMap(Optional::stream).collect(Collectors.toSet());
        return declared.entrySet().stream()
                .filter(parameter -> misspelt.contains(parameter.getKey()) || formParts.contains(parameter.getKey())
                        || !isUsable(sent.get(parameter.getKey()), parameter.getValue(),
                                parameter.getKey().equals(Paging.SORT)))
                .map(parameter -> new FieldViolation(parameter.getKey(), ErrorCodes.FIELD_INVALID))
                .toList();
    }

    /**
     * One {@code UNKNOWN_PARAMETER} per name that is none of this method and resembles none, at most
     * {@value #MAX_UNKNOWN_REPORTED}.
     */
    List<FieldViolation> unknown(Set<String> sent, Set<String> formParts) {
        return undeclared(sent, formParts)
                .filter(name -> meant(name).isEmpty() && !(files.contains(name) && formParts.contains(name)))
                .map(name -> REPEATABLE.matcher(name).matches() ? name : UNNAMED).distinct()
                .limit(MAX_UNKNOWN_REPORTED)
                .map(name -> new FieldViolation(name, ErrorCodes.FIELD_UNKNOWN_PARAMETER)).toList();
    }

    private Stream<String> undeclared(Set<String> sent, Set<String> formParts) {
        return Stream.concat(sent.stream(), formParts.stream()).filter(name -> !declared.containsKey(name));
    }

    /** The parameter a name stands for apart from its case and a path: {@code status} for {@code Status[0]}. */
    private Optional<String> meant(String name) {
        String withoutPath = PATH.split(name, 2)[0];
        return declared.keySet().stream().filter(withoutPath::equalsIgnoreCase).findFirst();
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
        return !mixed && Arrays.stream(values).allMatch(QueryParameters::hasUsableElements);
    }

    /** Spring would drop white space and control characters around an element of a list. */
    private static boolean hasUsableElements(@Nullable String value) {
        return value != null && Arrays.stream(value.split(SEPARATOR, -1)).allMatch(element -> !isEmpty(element)
                && element.trim().equals(element) && element.strip().equals(element));
    }

    /** {@code null} is what some containers make of a name without {@code =}. */
    private static boolean isEmpty(@Nullable String value) {
        return value == null || value.isBlank();
    }
}
