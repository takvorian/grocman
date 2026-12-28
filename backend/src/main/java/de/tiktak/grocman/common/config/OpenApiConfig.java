package de.tiktak.grocman.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI description (API-C-12). Kept free of build-specific values (version, host) on purpose: it is compared with
 * the committed {@code openapi/openapi.json}.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    /** API-C-4, API-C-5: the rule of {@code common.api.QueryParameterCheck}, said once for all operations. */
    private static final String QUERY_PARAMETERS = "Query parameters are read alike by every operation. Values are "
            + "written as in JSON: true or false, whole numbers in digits, enum values by their exact name, dates as "
            + "YYYY-MM-DD, instants as ISO 8601 in UTC. A parameter that is not wanted is left out: an empty one "
            + "(also only white space) is refused. A parameter of type array takes its values either as repeated name "
            + "(status=A&status=B) or as one text with commas (status=A,B), not both at once; only sort, whose values "
            + "contain a comma, may be repeated in any case. Every other parameter is sent at most once. Names with "
            + "an index or a dot (status[0], status.x) are refused. Whatever is refused is 400 VALIDATION_FAILED with "
            + "INVALID on the name of the parameter. Names an operation does not know are ignored, and headers or "
            + "form fields are never read as parameters.";

    @Bean
    OpenAPI grocmanOpenApi() {
        return new OpenAPI()
                .info(new Info().title("GrocMan API").version("v1").description(QUERY_PARAMETERS)
                        .license(new License().name("GPL-3.0").url("https://www.gnu.org/licenses/gpl-3.0.html")))
                .servers(List.of(new Server().url("/")));
    }
}
