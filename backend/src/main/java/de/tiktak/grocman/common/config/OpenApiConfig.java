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
    private static final String QUERY_PARAMETERS = "Query parameters are read alike by every operation. Values: true "
            + "or false; whole numbers in digits (leading zeros are accepted); enum values by their exact name; dates "
            + "as YYYY-MM-DD; instants as ISO 8601 with Z or an offset (a plus sign is encoded as %2B). No white space "
            + "around a value, only in a single free text. A parameter that is not wanted is left out: an empty one (also "
            + "only white space) is refused. A parameter of type array takes its values either as repeated name "
            + "(status=A&status=B) or as one text with commas (status=A,B), not both at once; only sort, whose values "
            + "contain a comma, may be repeated in any case. Every other parameter is sent at most once. Names with "
            + "an index or a dot (status[0], status.x) or in another case (Status) are refused. Whatever is refused "
            + "is 400 VALIDATION_FAILED with INVALID on the name of the parameter. A name an operation does not know "
            + "is ignored by GET and HEAD; every other method refuses it with UNKNOWN_PARAMETER on that name (on "
            + "\"query\" if the name is longer than 64 characters or has others than letters, digits and _ . - [ ]; "
            + "at most 10 are named). A query that cannot be decoded, a parameter without name and control characters "
            + "in a name are 400 MALFORMED_REQUEST. Headers and parts of a form are never read as parameters: a part "
            + "named like a parameter is refused with INVALID, any other part that is not declared, with or without a "
            + "file name, with UNKNOWN_PARAMETER. These answers come before the 403 of a missing permission "
            + "(FORBIDDEN), but after 401 and after the 403 answers about the session (CSRF_TOKEN_INVALID, "
            + "SESSION_REQUIRED, PASSWORD_CHANGE_REQUIRED). One exception: the CSRF check reads the query of a "
            + "changing request that carries neither an access token nor the header X-XSRF-TOKEN, so a query that "
            + "cannot be decoded or has a parameter without name is 400 MALFORMED_REQUEST there, before 401 and 403.";

    @Bean
    OpenAPI grocmanOpenApi() {
        return new OpenAPI()
                .info(new Info().title("GrocMan API").version("v1").description(QUERY_PARAMETERS)
                        .license(new License().name("GPL-3.0").url("https://www.gnu.org/licenses/gpl-3.0.html")))
                .servers(List.of(new Server().url("/")));
    }
}
