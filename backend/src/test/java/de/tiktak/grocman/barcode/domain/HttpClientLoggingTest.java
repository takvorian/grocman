package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.io.ClassPathResource;

/** Q-SEC-9, D34 (f): the HTTP client would log addresses and headers with their keys at DEBUG. */
class HttpClientLoggingTest {

    /** A logging context of its own: the levels of the other tests stay as they are. */
    private static LoggerContext shippedLevels(Level root) throws IOException {
        MutablePropertySources sources = new MutablePropertySources();
        new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yaml"))
                .forEach(sources::addLast);
        Map<String, String> levels = new Binder(ConfigurationPropertySources.from(sources))
                .bind("logging.level", Bindable.mapOf(String.class, String.class)).get();
        LoggerContext context = new LoggerContext();
        context.getLogger("ROOT").setLevel(root);
        levels.forEach((logger, level) -> context.getLogger(logger).setLevel(Level.valueOf(level)));
        return context;
    }

    @ParameterizedTest
    @ValueSource(strings = {"org.apache.hc.client5.http.headers", "org.apache.hc.client5.http.wire",
            "org.apache.hc.client5.http.impl.classic.InternalHttpClient"})
    void theHttpClient_logsNoRequests_evenWhenEverythingElseLogsAtDebug(String logger) throws IOException {
        LoggerContext context = shippedLevels(Level.TRACE);

        assertThat(context.getLogger("de.tiktak.grocman").isDebugEnabled()).isTrue();
        assertThat(context.getLogger(logger).isInfoEnabled()).isFalse();
    }
}
