package de.tiktak.grocman;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Q-NF-4: without the dev/test profiles the application logs ECS JSON lines and never logs request details.
 * Starts a context with the real application.yaml but without beans, so no database is needed.
 */
@ExtendWith(OutputCaptureExtension.class)
class StructuredLoggingTest {

    private static final String MARKER = "structured-logging-check";

    @Test
    void logLines_areStructuredJsonOutsideDevAndTest(CapturedOutput output) {
        // Logging is initialised once per JVM; reset it so this context configures it, and again afterwards.
        LoggingSystem loggingSystem = LoggingSystem.get(getClass().getClassLoader());
        loggingSystem.cleanUp();
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(NoBeans.class)
                .web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF).run()) {
            assertThat(context.getEnvironment().getActiveProfiles()).isEmpty();
            assertThat(context.getEnvironment().getProperty("spring.mvc.log-request-details")).isEqualTo("false");
            LoggerFactory.getLogger(StructuredLoggingTest.class).info(MARKER);
        } finally {
            loggingSystem.cleanUp();
        }

        String line = output.getOut().lines().filter(text -> text.contains(MARKER)).findFirst().orElseThrow();
        JsonNode json = JsonMapper.builder().build().readTree(line);
        assertThat(json.path("message").asString()).isEqualTo(MARKER);
        assertThat(json.has("@timestamp")).isTrue();
        assertThat(json.path("log").path("level").asString()).isEqualTo("INFO");
    }

    @Configuration(proxyBeanMethods = false)
    static class NoBeans {
    }
}
