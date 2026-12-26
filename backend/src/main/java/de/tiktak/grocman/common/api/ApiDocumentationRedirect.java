package de.tiktak.grocman.common.api;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * API-C-12: the interactive documentation lives at {@value #SWAGGER_UI_PATH} ({@code springdoc.swagger-ui.path}).
 * {@value #LEGACY_SWAGGER_UI_PATH}, springdoc's default address that many links and habits use, redirects there
 * instead of answering 404. Both need a signed-in user like the rest of the documentation ({@code ApiSecurity}).
 */
@Component
public class ApiDocumentationRedirect implements WebMvcConfigurer {

    /** The configured address of the Swagger UI, which springdoc redirects to its {@code index.html}. */
    static final String SWAGGER_UI_PATH = "/swagger-ui";
    /** springdoc's default address of the Swagger UI. */
    static final String LEGACY_SWAGGER_UI_PATH = "/swagger-ui.html";

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController(LEGACY_SWAGGER_UI_PATH, SWAGGER_UI_PATH);
    }
}
