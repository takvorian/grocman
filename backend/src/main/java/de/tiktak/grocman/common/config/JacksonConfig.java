package de.tiktak.grocman.common.config;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.tiktak.grocman.common.api.StrictInstantDeserializer;
import de.tiktak.grocman.common.api.StrictLocalDateDeserializer;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.type.LogicalType;

/**
 * API-C-1: JSON values must have their JSON type. No coercion between scalars (a number is not a text, date, boolean
 * or enum; a text is not a number or boolean), empty strings and empty arrays never become {@code null}, no single
 * values unwrapped from or wrapped into arrays, enums only by their exact name, dates only as {@code YYYY-MM-DD} and
 * instants only as ISO-8601 strings. Integers for decimal numbers stay allowed ({@code 1} for {@code 1.0}). A property
 * name twice in one object is unreadable JSON (400 {@code MALFORMED_REQUEST}), not "the last one wins".
 */
@Configuration(proxyBeanMethods = false)
public class JacksonConfig {

    @Bean
    JsonMapperBuilderCustomizer strictJsonTypes() {
        return builder -> builder
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .addModule(new SimpleModule("strictDates")
                        .addDeserializer(Instant.class, new StrictInstantDeserializer())
                        .addDeserializer(LocalDate.class, new StrictLocalDateDeserializer()))
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS, MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS,
                        MapperFeature.ACCEPT_CASE_INSENSITIVE_VALUES)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT,
                        DeserializationFeature.ACCEPT_EMPTY_STRING_AS_NULL_OBJECT,
                        DeserializationFeature.ACCEPT_EMPTY_ARRAY_AS_NULL_OBJECT,
                        DeserializationFeature.UNWRAP_SINGLE_VALUE_ARRAYS,
                        DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
                .enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                .disable(EnumFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL, EnumFeature.READ_ENUMS_USING_TO_STRING)
                .withCoercionConfigDefaults(config -> config
                        .setAcceptBlankAsEmpty(false)
                        .setCoercion(CoercionInputShape.EmptyString, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.EmptyArray, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.String, CoercionAction.Fail))
                .withCoercionConfig(LogicalType.Textual, config -> config
                        .setCoercion(CoercionInputShape.EmptyString, CoercionAction.AsEmpty))
                .withCoercionConfig(LogicalType.Float, config -> config
                        .setCoercion(CoercionInputShape.Integer, CoercionAction.TryConvert));
    }

    /**
     * API-C, contract truth: a response never contains a {@code null} property. An optional ({@code @Nullable})
     * property is absent, in nested records and list elements too; a map entry with a {@code null} value is left out
     * as well. Serialisation only: in a request, JSON {@code null} still means "clear" ({@code Patch.ofNull()}).
     */
    @Bean
    JsonMapperBuilderCustomizer absentInsteadOfNull() {
        return builder -> builder.changeDefaultPropertyInclusion(inclusion -> inclusion
                .withValueInclusion(JsonInclude.Include.NON_NULL)
                .withContentInclusion(JsonInclude.Include.NON_NULL));
    }
}
