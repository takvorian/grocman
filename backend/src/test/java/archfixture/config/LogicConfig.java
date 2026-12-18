package archfixture.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Configuration class with logic outside {@code @Bean} methods: public and private helpers, nested class. */
@Configuration(proxyBeanMethods = false)
public class LogicConfig {

    @Bean
    String name() {
        return "name";
    }

    public int compute(int value) {
        return twice(value);
    }

    private int twice(int value) {
        return value > 0 ? value * 2 : 0;
    }

    public static final class Calculator {
        int add(int a, int b) {
            return a + b;
        }
    }
}
