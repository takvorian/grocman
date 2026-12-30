package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.GrocmanApplication;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * W25.5 (review L4): refreshing the texts after a change needs no second connection while the change still holds its
 * own. An application of its own with a pool of one connection, on an H2 database of its own (not an {@code *IT}).
 */
class TextRefreshPoolTest {

    private static final String KEY = "server.i18nTest.message";

    @Test
    void changeIsVisible_withAPoolOfOneConnection() {
        try (ConfigurableApplicationContext context = start()) {
            UiText german = context.getBean(UiTextRepository.class).findAllWithLanguage().stream()
                    .filter(text -> text.getTextKey().equals(KEY) && text.getLanguage().getCode().equals("de"))
                    .findFirst().orElseThrow();

            context.getBean(TextMaintenanceService.class)
                    .save(List.of(new TextChange(KEY, "de", "Nur Server (geändert)", german.getVersion())));

            assertThat(context.getBean(DatabaseMessageResolver.class).resolve(KEY, Locale.GERMAN))
                    .isEqualTo("Nur Server (geändert)");
        }
    }

    private static ConfigurableApplicationContext start() {
        return new SpringApplicationBuilder(GrocmanApplication.class).profiles("test").run("--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:pool-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1",
                "--spring.datasource.username=sa",
                "--spring.datasource.password=",
                "--spring.datasource.hikari.maximum-pool-size=1",
                "--spring.datasource.hikari.connection-timeout=250",
                "--grocman.admin.username=pool",
                "--grocman.admin.password=first-password");
    }
}
