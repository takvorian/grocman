package de.tiktak.grocman.setting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import de.tiktak.grocman.GrocmanApplication;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FM-SET, Q-NF-5: bringing the settings up to date needs no second connection, and a commit does not wait for a reader
 * that waits for a connection. An application of its own with a pool of one connection, on an H2 database of its own
 * (not an {@code *IT}).
 */
class SettingsRefreshPoolTest {

    private static final long WAIT_SECONDS = 60;

    @Test
    void changeIsVisible_withAPoolOfOneConnection() throws Exception {
        try (ConfigurableApplicationContext context = start()) {
            SettingRepository repository = context.getBean(SettingRepository.class);
            TransactionTemplate transactions = new TransactionTemplate(
                    context.getBean(PlatformTransactionManager.class));
            CountDownLatch readerLoads = new CountDownLatch(1);
            SettingRepository observed = mock(SettingRepository.class, delegatesTo(repository));
            doAnswer(call -> {
                readerLoads.countDown();
                return repository.findAllStored(call.getArgument(0));
            }).when(observed).findAllStored(anyString());
            SettingsService settings = new SettingsService(observed, context.getBean(SettingRegistry.class),
                    context.getBean(SecretCipher.class));
            FutureTask<ZoneId> reader = new FutureTask<>(settings::timeZone);

            transactions.executeWithoutResult(status -> {
                repository.saveAndFlush(Setting.global(GeneralSettings.TIME_ZONE.key(), "Asia/Tokyo"));
                settings.changed();
                Thread.ofPlatform().daemon().start(reader); // loads the first snapshot, needs the only connection
                await(readerLoads);
            });

            assertThat(reader.get(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo(ZoneId.of("Asia/Tokyo"));
            assertThat(settings.timeZone()).isEqualTo(ZoneId.of("Asia/Tokyo"));
            transactions.executeWithoutResult(status -> {
                repository.findByOwnerIdAndSettingKey(Setting.GLOBAL_OWNER, GeneralSettings.TIME_ZONE.key())
                        .orElseThrow().changeValue("America/Lima");
                settings.changed();
            });
            assertThat(transactions.<ZoneId>execute(status -> settings.timeZone()))
                    .isEqualTo(ZoneId.of("America/Lima"));
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private static ConfigurableApplicationContext start() {
        return new SpringApplicationBuilder(GrocmanApplication.class).profiles("test").run("--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:pool-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1",
                "--spring.datasource.username=sa",
                "--spring.datasource.password=",
                "--spring.datasource.hikari.maximum-pool-size=1",
                "--spring.datasource.hikari.connection-timeout=3000",
                "--grocman.admin.username=pool",
                "--grocman.admin.password=first-password");
    }
}
