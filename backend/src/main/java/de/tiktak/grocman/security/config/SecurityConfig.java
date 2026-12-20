package de.tiktak.grocman.security.config;

import de.tiktak.grocman.security.api.ApiSecurity;
import de.tiktak.grocman.security.api.SessionSettings;
import de.tiktak.grocman.security.api.SessionCookieSerializer;
import de.tiktak.grocman.security.domain.SecurityBootstrap;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/** Wiring of the security module; the rules themselves are in {@link ApiSecurity} and the annotations. */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
@EnableConfigurationProperties(SessionSettings.class)
public class SecurityConfig {

    /** Token requests first: their chain only matches bearer requests and the token sign-in. */
    private static final int STATELESS_CHAIN_ORDER = 1;
    private static final int SESSION_CHAIN_ORDER = 2;

    /** Placeholders such as {@code {value}} in {@code @PreAuthorize} of meta-annotations (RequiresPermission). */
    @Bean
    static AnnotationTemplateExpressionDefaults annotationTemplateExpressionDefaults() {
        return new AnnotationTemplateExpressionDefaults();
    }

    /** Q-SEC-4: BCrypt in the upgradeable {@code {bcrypt}…} format. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    @Order(STATELESS_CHAIN_ORDER)
    SecurityFilterChain statelessFilterChain(HttpSecurity http,
            ApiSecurity apiSecurity) throws Exception {
        return apiSecurity.statelessChain(http);
    }

    @Bean
    @Order(SESSION_CHAIN_ORDER)
    SecurityFilterChain sessionFilterChain(HttpSecurity http,
            ApiSecurity apiSecurity) throws Exception {
        return apiSecurity.sessionChain(http);
    }

    /** Session cookie (Q-SEC-2); replaces Spring Boot's serializer. */
    @Bean
    SessionCookieSerializer sessionCookieSerializer(SessionSettings settings) {
        return new SessionCookieSerializer(settings);
    }

    /** Shipped roles and first administrator (Q-SEC-6, Q-SEC-8), after Liquibase and before requests are served. */
    @Bean
    SmartInitializingSingleton securityBootstrapAtStart(SecurityBootstrap bootstrap) {
        return bootstrap::initialize;
    }
}
