package de.tiktak.grocman.common.error;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.SpecVersion;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.stereotype.Component;

/** Documents the problem schema with {@code code} and {@code errors} as {@code default} response of every operation. */
@Component
public class ProblemOpenApiCustomizer implements OpenApiCustomizer {

    static final String DEFAULT_RESPONSE = "default";
    private static final String SCHEMA_REF = "#/components/schemas/Problem";

    @Override
    public void customise(OpenAPI openApi) {
        boolean openApi31 = openApi.getSpecVersion() == SpecVersion.V31;
        ModelConverters.getInstance(openApi31).readAll(ProblemResponse.class)
                .forEach((name, schema) -> openApi.getComponents().addSchemas(name, schema));
        ApiResponse problem = new ApiResponse()
                .description("Error as RFC 9457 problem details (API-C-5).")
                .content(new Content().addMediaType(
                        org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                        new MediaType().schema(new Schema<>().$ref(SCHEMA_REF))));
        openApi.getPaths().values().forEach(path -> path.readOperations()
                .forEach(operation -> operation.getResponses().addApiResponse(DEFAULT_RESPONSE, problem)));
    }
}
