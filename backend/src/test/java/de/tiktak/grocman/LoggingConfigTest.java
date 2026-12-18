package de.tiktak.grocman;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/** Q-NF-4: structured (ECS JSON) console logs outside dev/test; request details are never logged. */
class LoggingConfigTest {

    @Test
    void productionLogs_areStructuredAndWithoutRequestDetails() throws IOException {
        List<PropertySource<?>> documents = new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yaml"));

        assertThat(documents).anySatisfy(document -> {
            assertThat(document.getProperty("spring.config.activate.on-profile")).isEqualTo("!dev & !test");
            assertThat(document.getProperty("logging.structured.format.console")).isEqualTo("ecs");
        });
        assertThat(String.valueOf(documents.getFirst().getProperty("spring.mvc.log-request-details")))
                .isEqualTo("false");
    }
}
