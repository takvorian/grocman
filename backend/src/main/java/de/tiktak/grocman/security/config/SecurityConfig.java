package de.tiktak.grocman.security.config;

import de.tiktak.grocman.security.api.ApiSecurity;
import de.tiktak.grocman.security.api.SessionSettings;
import de.tiktak.grocman.security.api.WebSessions;
import de.tiktak.grocman.security.domain.SecurityBootstrap;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.session.autoconfigure.DefaultCookieSerializerCustomizer;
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

    /** Token requests first: their chain only matches requests with {@code Authorization: Bearer}. */
    private static final int BEARER_TOKEN_CHAIN_ORDER = 1;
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
    @Order(BEARER_TOKEN_CHAIN_ORDER)
    SecurityFilterChain bearerTokenFilterChain(HttpSecurity http,
            ApiSecurity apiSecurity) throws Exception {
        return apiSecurity.bearerTokenChain(http);
    }

    @Bean
    @Order(SESSION_CHAIN_ORDER)
    SecurityFilterChain sessionFilterChain(HttpSecurity http,
            ApiSecurity apiSecurity) throws Exception {
        return apiSecurity.sessionChain(http);
    }

    /** "Stay signed in" (Q-SEC-2): the session cookie becomes persistent when WebSessions marks the request. */
    @Bean
    DefaultCookieSerializerCustomizer rememberMeSessionCookie() {
        return serializer -> serializer.setRememberMeRequestAttribute(WebSessions.REMEMBER_ME_ATTRIBUTE);
    }

    /** Shipped roles and first administrator (Q-SEC-6, Q-SEC-8), after Liquibase and before requests are served. */
    @Bean
    SmartInitializingSingleton securityBootstrapAtStart(SecurityBootstrap bootstrap) {
        return bootstrap::initialize;
    }
}
