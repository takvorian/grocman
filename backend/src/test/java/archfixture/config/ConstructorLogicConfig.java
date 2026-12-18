package archfixture.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Logic in an explicit no-argument constructor, without any field (one violation). */
@Configuration(proxyBeanMethods = false)
public class ConstructorLogicConfig {

    public ConstructorLogicConfig() {
        Integer.parseInt(Integer.toString(3 > 2 ? 2 : 1));
    }

    @Bean
    String text() {
        return "text";
    }
}
