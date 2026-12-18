package de.tiktak.grocman.common.json;

import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads JSON from third-party systems (barcode lookups, recipe imports). Lenient on purpose: Jackson's default
 * coercions apply ({@code "5"} is read as a number) and unknown properties are ignored.
 * <p>
 * The injected {@code JsonMapper} is the strict API mapper (API-C-1): never read external JSON with it, and never use
 * this class for request bodies of the own API. Deliberately not a {@code JsonMapper} bean: a second one would make
 * Spring Boot's auto-configured API mapper back off or become ambiguous.
 */
@Component
public class ExternalJson {

    private final JsonMapper mapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public <T> T read(String json, Class<T> type) {
        return mapper.readValue(json, type);
    }

    /** For everything beyond {@link #read}: trees, generic types, streams. */
    public JsonMapper mapper() {
        return mapper;
    }

    /**
     * Builder for an outbound client whose JSON converter uses the lenient mapper. Spring Boot's own
     * {@code RestClient.Builder} would use the strict API mapper.
     */
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder().configureMessageConverters(converters -> converters.registerDefaults()
                .withJsonConverter(new JacksonJsonHttpMessageConverter(mapper)));
    }
}
