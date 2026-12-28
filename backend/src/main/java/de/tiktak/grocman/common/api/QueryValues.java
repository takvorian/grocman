package de.tiktak.grocman.common.api;

import java.beans.PropertyEditorSupport;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.PropertyEditorRegistry;
import org.springframework.core.MethodParameter;
import org.springframework.core.ResolvableType;
import org.springframework.core.convert.converter.Converter;
import org.springframework.core.convert.converter.ConverterFactory;
import org.springframework.format.FormatterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * API-C-1, API-C-5: a value in the query or the path is written as in JSON: {@code true} and {@code false}, whole
 * numbers in digits, enums by their exact name, dates and instants as {@link IsoTimes} reads them. Spring's own
 * conversion also takes {@code yes}, {@code 0x1F}, {@code "1 2"} (as 12), {@code purchase} or milliseconds.
 */
@Component
public class QueryValues implements WebMvcConfigurer {

    private static final Pattern WHOLE_NUMBER = Pattern.compile("-?\\d+");
    private static final Pattern DECIMAL_NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?([eE][+-]?\\d+)?");
    private static final List<Form<?>> FORMS = List.of(
            new Form<>(Boolean.class, QueryValues::toBoolean),
            new Form<>(Integer.class, text -> Integer.valueOf(matching(WHOLE_NUMBER, text))),
            new Form<>(Long.class, text -> Long.valueOf(matching(WHOLE_NUMBER, text))),
            new Form<>(BigDecimal.class, text -> new BigDecimal(matching(DECIMAL_NUMBER, text))),
            new Form<>(LocalDate.class, text -> IsoTimes.date(text).orElseThrow(QueryValues::notInThisForm)),
            new Form<>(Instant.class, text -> IsoTimes.instant(text).orElseThrow(QueryValues::notInThisForm)));

    /** How values of a type are written; {@code reader} throws {@link IllegalArgumentException} for anything else. */
    private record Form<T>(Class<T> type, Function<String, T> reader) {

        void addTo(FormatterRegistry registry) {
            registry.addConverter(String.class, type, reader::apply);
        }
    }

    @Override
    public void addFormatters(FormatterRegistry registry) {
        FORMS.forEach(form -> form.addTo(registry));
        registry.addConverterFactory(new ExactEnums());
    }

    /**
     * The same forms as editors of a data binder: after a failed conversion Spring tries its default editors, which
     * are lenient again; an editor registered for the type takes their place.
     */
    static void registerEditors(PropertyEditorRegistry registry) {
        FORMS.forEach(form -> registry.registerCustomEditor(form.type(), new FormEditor(form)));
        registry.registerCustomEditor(boolean.class, new FormEditor(formOf(Boolean.class)));
        registry.registerCustomEditor(int.class, new FormEditor(formOf(Integer.class)));
        registry.registerCustomEditor(long.class, new FormEditor(formOf(Long.class)));
    }

    /**
     * The same for the enum of a parameter or of the elements of a list: Spring's fallback would read the constant
     * with white space around it.
     */
    static void registerEnumEditor(PropertyEditorRegistry registry, @Nullable MethodParameter parameter) {
        if (parameter != null) {
            ResolvableType type = ResolvableType.forMethodParameter(parameter);
            Class<?> value = (type.hasGenerics() ? type.getGeneric(0) : type).resolve(Object.class);
            if (value.isEnum()) {
                registry.registerCustomEditor(value, new FormEditor(new Form<>(Object.class,
                        text -> constant(value, text))));
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Object constant(Class<?> type, String text) {
        return Enum.valueOf((Class<? extends Enum>) type, text);
    }

    private static Form<?> formOf(Class<?> type) {
        return FORMS.stream().filter(form -> form.type() == type).findFirst().orElseThrow();
    }

    private static Boolean toBoolean(String text) {
        return switch (text) {
            case "true" -> Boolean.TRUE;
            case "false" -> Boolean.FALSE;
            default -> throw notInThisForm();
        };
    }

    private static String matching(Pattern pattern, String text) {
        if (!pattern.matcher(text).matches()) {
            throw notInThisForm();
        }
        return text;
    }

    private static IllegalArgumentException notInThisForm() {
        return new IllegalArgumentException("Not a value of this type in the form of the API");
    }

    private static final class FormEditor extends PropertyEditorSupport {

        private final Form<?> form;

        FormEditor(Form<?> form) {
            this.form = form;
        }

        @Override
        public void setAsText(String text) {
            setValue(form.reader().apply(text));
        }
    }

    @SuppressWarnings("rawtypes") // the bound of the factory is the raw type, as in Spring's own
    private static final class ExactEnums implements ConverterFactory<String, Enum> {

        @Override
        @SuppressWarnings("unchecked")
        public <T extends Enum> Converter<String, T> getConverter(Class<T> type) {
            return text -> (T) Enum.valueOf(type, text);
        }
    }
}
