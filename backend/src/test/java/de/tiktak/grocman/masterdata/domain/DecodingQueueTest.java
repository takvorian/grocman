package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** FM-L-2: one picture is decoded at a time, and waiting for it is bounded. */
@Timeout(60)
class DecodingQueueTest {

    private static final Duration PATIENT = Duration.ofSeconds(30);
    /** Far below {@link #PATIENT}: whoever waits for the decoder is not back by then. */
    private static final Duration AT_ONCE = Duration.ofSeconds(5);
    private static final Duration IMPATIENT = Duration.ofMillis(20);

    private final DecodingQueue queue = new DecodingQueue();
    private final List<String> events = new CopyOnWriteArrayList<>();
    private final CountDownLatch firstStarted = new CountDownLatch(1);
    private final CountDownLatch firstMayEnd = new CountDownLatch(1);

    @Test
    void secondWaitsForTheFirst_thirdGivesUp() throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Boolean> first = startFirst(executor);
            Future<Boolean> second = executor.submit(() -> queue.run(PATIENT, () -> events.add("second")));
            try {
                awaitWaiting(1);
                assertRefused(() -> queue.run(IMPATIENT, () -> events.add("third")));
                assertThat(events).containsExactly("first starts");
            } finally {
                firstMayEnd.countDown();
            }
            assertThat(first.get(PATIENT.toSeconds(), TimeUnit.SECONDS)).isTrue();
            assertThat(second.get(PATIENT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        }
        assertThat(events).containsExactly("first starts", "first ends", "second");
    }

    @Test // each waiting upload keeps its file in memory: beyond the bound the next one is refused without waiting
    void fullQueue_refusesAtOnce() throws Exception {
        try (ExecutorService executor = Executors.newCachedThreadPool()) {
            Future<Boolean> first = startFirst(executor);
            List<Future<Boolean>> waiting = new ArrayList<>();
            try {
                for (int index = 0; index < DecodingQueue.MAX_WAITING; index++) {
                    waiting.add(executor.submit(() -> queue.run(PATIENT, () -> events.add("waited"))));
                    awaitWaiting(index + 1);
                }
                Future<?> next = executor.submit(
                        () -> assertRefused(() -> queue.run(PATIENT, () -> events.add("one too many"))));
                next.get(AT_ONCE.toSeconds(), TimeUnit.SECONDS);
                assertThat(events).containsExactly("first starts");
            } finally {
                firstMayEnd.countDown();
            }
            assertThat(first.get(PATIENT.toSeconds(), TimeUnit.SECONDS)).isTrue();
            for (Future<Boolean> upload : waiting) {
                assertThat(upload.get(PATIENT.toSeconds(), TimeUnit.SECONDS)).isTrue();
            }
        }
        assertThat(events).hasSize(2 + DecodingQueue.MAX_WAITING).doesNotContain("one too many");
    }

    @Test // a damaged picture does not block the next one
    void failedDecoding_letsTheNextIn() {
        assertThatThrownBy(() -> queue.run(IMPATIENT, () -> {
            throw new IllegalStateException("damaged");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(queue.<String>run(IMPATIENT, () -> "next")).isEqualTo("next");
    }

    @Test // the thread stays interrupted, nothing is decoded and the decoder stays usable
    void interruptedWait_isRefused() throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Boolean> first = startFirst(executor);
            CountDownLatch handled = new CountDownLatch(1);
            Thread waiting = Thread.ofPlatform().start(() -> {
                assertRefused(() -> queue.run(PATIENT, () -> events.add("interrupted")));
                if (Thread.currentThread().isInterrupted()) {
                    handled.countDown();
                }
            });
            try {
                awaitWaiting(1);
                waiting.interrupt();
                assertThat(await(handled)).isTrue();
            } finally {
                firstMayEnd.countDown();
            }
            assertThat(first.get(PATIENT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        }
        assertThat(queue.<String>run(IMPATIENT, () -> "next")).isEqualTo("next");
        assertThat(events).containsExactly("first starts", "first ends");
    }

    static boolean await(CountDownLatch latch) {
        try {
            return latch.await(PATIENT.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private Future<Boolean> startFirst(ExecutorService executor) {
        Future<Boolean> first = executor.submit(() -> queue.run(PATIENT, () -> {
            events.add("first starts");
            firstStarted.countDown();
            boolean told = await(firstMayEnd);
            events.add("first ends");
            return told;
        }));
        assertThat(await(firstStarted)).isTrue();
        return first;
    }

    private void awaitWaiting(int count) {
        long deadline = System.nanoTime() + PATIENT.toNanos();
        while (queue.waiting() < count) {
            assertThat(System.nanoTime()).as("Uploads waiting for the decoder: %d", queue.waiting())
                    .isLessThan(deadline);
            Thread.onSpinWait();
        }
    }

    private static void assertRefused(Runnable upload) {
        assertThatThrownBy(upload::run).isInstanceOfSatisfying(ConflictException.class,
                busy -> assertThat(busy.getCode()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION));
    }
}
