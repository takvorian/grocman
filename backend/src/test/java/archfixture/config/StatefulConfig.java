package archfixture.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Configuration class with state and constructor injection (two violations: field, constructor). */
@Configuration(proxyBeanMethods = false)
public class StatefulConfig {

    private static final int LIMIT = 3;

    private final int factor;

    public StatefulConfig(Environment environment) {
        factor = environment.getActiveProfiles().length > LIMIT ? 2 : 1;
    }

    @Bean
    Integer factor() {
        return factor;
    }
}
