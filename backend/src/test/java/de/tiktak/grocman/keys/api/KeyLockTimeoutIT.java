package de.tiktak.grocman.keys.api;

import static de.tiktak.grocman.keys.api.KeyApi.WRITER;
import static de.tiktak.grocman.keys.api.KeyApi.key;
import static de.tiktak.grocman.keys.api.KeyApi.keysOf;
import static de.tiktak.grocman.keys.api.KeyApi.unique;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.keys.domain.TestKeyUsageCounter;
import de.tiktak.grocman.keys.persistence.KeyTypeRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * H8, Q-NF-2: a request waiting for the lock of a key type gives up after {@link KeyTypeRepository#LOCK_TIMEOUT_MILLIS}
 * with 409 {@code CONCURRENT_MODIFICATION} and a WARN line, on H2, MariaDB and PostgreSQL.
 */
@IntegrationTest
@Import(TestKeyUsageCounter.class)
@ExtendWith(OutputCaptureExtension.class)
class KeyLockTimeoutIT {

    /** How long the other transaction holds the lock at most: well beyond the timeout. */
    private static final Duration HOLD = Duration.ofSeconds(20);
    /** Slack for request handling on a slow machine. */
    private static final Duration SLACK = Duration.ofSeconds(4);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private KeyTypeRepository keyTypes;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void waitingForTheKeyTypeLock_endsWithAConflictWithinTheTimeout(CapturedOutput output) throws Exception {
        KeyApi api = new KeyApi(mvc, json);
        long typeId = api.createKeyType().get("id").asLong();
        JsonNode created = api.createKey(typeId, key(unique("Key"), "#121212", false, true));
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        MockHttpServletResponse response;
        long waitedMillis;
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> holder = executor.submit(() -> new TransactionTemplate(transactionManager)
                    .executeWithoutResult(status -> {
                        keyTypes.findLockedById(typeId).orElseThrow();
                        locked.countDown();
                        await(release);
                    }));
            assertThat(locked.await(HOLD.toSeconds(), TimeUnit.SECONDS)).isTrue();
            long start = System.nanoTime();
            Map<String, Object> body = new LinkedHashMap<>(key(created.get("name").asString(), "#131313", false,
                    true));
            body.put("version", 0);
            response = api.putJson(keysOf(typeId) + "/" + created.get("id").asLong(), body, WRITER).andReturn()
                    .getResponse();
            waitedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            release.countDown();
            holder.get();
        }

        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(409);
        assertThat(json.readTree(response.getContentAsString()).get("code").asString())
                .isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION);
        assertThat(waitedMillis).isLessThan(KeyTypeRepository.LOCK_TIMEOUT_MILLIS + SLACK.toMillis());
        assertThat(output).contains("Lock failure answered with 409");
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(HOLD.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
