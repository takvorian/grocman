package de.tiktak.grocman.setting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.GrocmanApplication;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Q-SEC-9, section 3.4: without a usable GROCMAN_SECRET_KEY the application refuses to start, except in the
 * {@code dev} profile, which ships a development key. Not an {@code *IT}: the start does not depend on the database.
 */
class SecretKeyStartTest {

    @Test
    void missingKey_failsTheStart() {
        assertThatThrownBy(() -> start("").close())
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GROCMAN_SECRET_KEY is not set");
    }

    @Test
    void shortKey_failsTheStart() {
        assertThatThrownBy(() -> start("only-twenty-chars-xx").close())
                .rootCause()
                .hasMessageContaining("at least 32 characters");
    }

    @Test
    void developmentKeyOutsideDev_failsTheStart() {
        assertThatThrownBy(() -> start(SecretCipher.DEVELOPMENT_KEY).close())
                .rootCause()
                .hasMessageContaining("development key");
    }

    @Test
    void developmentProfile_startsWithItsKey() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(GrocmanApplication.class)
                .profiles("test", "dev").run(commonArguments())) {
            assertThat(context.getBean(SecretCipher.class)).isNotNull();
        }
    }

    private static ConfigurableApplicationContext start(String secretKey) {
        String[] common = commonArguments();
        String[] arguments = java.util.Arrays.copyOf(common, common.length + 1);
        arguments[common.length] = "--grocman.settings.secret-key=" + secretKey;
        return new SpringApplicationBuilder(GrocmanApplication.class).profiles("test").run(arguments);
    }

    private static String[] commonArguments() {
        return new String[] {"--server.port=0",
            "--spring.datasource.url=jdbc:h2:mem:secret-key-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1",
            "--spring.datasource.username=sa",
            "--spring.datasource.password=",
            "--grocman.admin.password=first-password"};
    }
}
