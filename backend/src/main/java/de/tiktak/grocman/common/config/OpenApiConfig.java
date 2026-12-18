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

    @Bean
    OpenAPI grocmanOpenApi() {
        return new OpenAPI()
                .info(new Info().title("GrocMan API").version("v1")
                        .license(new License().name("GPL-3.0").url("https://www.gnu.org/licenses/gpl-3.0.html")))
                .servers(List.of(new Server().url("/")));
    }
}
