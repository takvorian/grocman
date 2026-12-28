package de.tiktak.grocman.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import de.tiktak.grocman.stock.domain.StockBooked;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;

/** FM-N-1: a booking neither waits for the run it causes nor fails with it. */
class NotificationsAfterBookingsTest {

    private static final long WAIT_SECONDS = 30;

    private final NotificationRun run = mock(NotificationRun.class);
    private NotificationsAfterBookings afterBookings;

    @AfterEach
    void close() {
        afterBookings.close();
    }

    private NotificationsAfterBookings withDelay(String delay) {
        afterBookings = new NotificationsAfterBookings(run, delay);
        return afterBookings;
    }

    private static StockBooked booking(Long... products) {
        return new StockBooked(1, Set.of(products), Set.of(1L));
    }

    @Test // FM-N-1: the booking goes on while the run is still at work, in another thread
    void run_happensInAThreadOfItsOwn() throws Exception {
        CompletableFuture<Thread> runner = new CompletableFuture<>();
        CountDownLatch answered = new CountDownLatch(1);
        doAnswer(_ -> {
            boolean before = answered.await(WAIT_SECONDS, TimeUnit.SECONDS);
            return before && runner.complete(Thread.currentThread());
        }).when(run).compare(Set.of(7L));

        withDelay("0s").booked(booking(7L));
        answered.countDown(); // not reached while the run is waited for

        assertThat(runner.get(WAIT_SECONDS, TimeUnit.SECONDS)).isNotSameAs(Thread.currentThread());
    }

    @Test // FM-N-1: bookings that come close together share a run
    void bookings_shareARun() {
        withDelay("24h").booked(booking(1L, 2L));
        afterBookings.booked(booking(2L, 3L));

        afterBookings.runWaiting();
        afterBookings.runWaiting();

        verify(run).compare(Set.of(1L, 2L, 3L));
    }

    @Test // FM-N-1: a failure is only logged, and the next booking gets its run
    void failure_isOnlyLogged() {
        doThrow(new CannotAcquireLockException("busy")).when(run).compare(anyCollection());
        withDelay("24h").booked(booking(1L));

        assertThatCode(afterBookings::runWaiting).doesNotThrowAnyException();
        afterBookings.booked(booking(2L));
        afterBookings.runWaiting();

        verify(run).compare(Set.of(2L));
    }

    @Test // FM-N-1: a booking answered while the application ends
    void bookingAtTheEnd_doesNotFail() {
        withDelay("0s").close();

        assertThatCode(() -> afterBookings.booked(booking(1L))).doesNotThrowAnyException();
        verify(run, never()).compare(any());
    }
}
