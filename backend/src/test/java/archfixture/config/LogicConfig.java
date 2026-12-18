package archfixture.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Configuration class with logic outside {@code @Bean} methods. */
@Configuration(proxyBeanMethods = false)
public class LogicConfig {

    @Bean
    String name() {
        return "name";
    }

    public int compute(int value) {
        return value * 2;
    }
}
