package de.tiktak.grocman.testsupport;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Runs requests of a test at the same moment, each in a thread of its own. */
public final class ParallelRequests {

    private static final long TIMEOUT_SECONDS = 60;

    private ParallelRequests() {
    }

    /** Runs {@code request} {@code count} times at once. */
    public static <T> List<T> run(int count, Callable<T> request) throws Exception {
        return run(Collections.nCopies(count, request));
    }

    /** Runs all {@code requests} at once and returns their results in the given order. */
    public static <T> List<T> run(List<Callable<T>> requests) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<T> results = new ArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(requests.size());
        try {
            List<Future<T>> futures = requests.stream().map(request -> executor.submit(() -> {
                start.await();
                return request.call();
            })).toList();
            start.countDown();
            for (Future<T> future : futures) {
                results.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }
}
