package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.error.ConcurrencyFailures;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.file.domain.FileTooLargeException;
import de.tiktak.grocman.masterdata.domain.PreparedPicture;
import de.tiktak.grocman.masterdata.domain.ProductPicture;
import de.tiktak.grocman.masterdata.domain.ProductPictureService;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Brings one picture after the other from Grocy to its product (FM-P-9): fetched and decoded outside any transaction,
 * attached in one of its own. A picture that fails costs only itself; the rest is given up only when Grocy as a whole
 * does not answer any more. One object per run.
 */
final class PictureTransfer {

    /** Failures in a row after which Grocy is asked whether it is still there. */
    static final int MAX_FAILURES_IN_A_ROW = 5;
    /** Pictures of a run without an answer in time after which no more are fetched: each costs the whole limit. */
    static final int MAX_TIMEOUTS = 10;
    static final Duration PAUSE = Duration.ofSeconds(2);
    private static final Set<Integer> NO_SUCH_FILE = Set.of(HttpStatus.NOT_FOUND.value(),
            HttpStatus.BAD_REQUEST.value());
    /** A server, or a proxy before it, that is busy or limits the requests. */
    private static final Set<Integer> NOT_NOW = Set.of(HttpStatus.REQUEST_TIMEOUT.value(),
            HttpStatus.TOO_MANY_REQUESTS.value());
    private static final int BYTES_PER_MEBIBYTE = 1024 * 1024;

    private final GrocyClient grocy;
    private final Services services;
    private int failuresInARow;
    private int timeouts;
    /** Pictures planned that were not asked for yet. */
    private int waiting;
    /** The latest time a picture could not be fetched, counted over all runs. */
    private long lastMissedTurn;

    /** @param transaction for one picture each */
    record Services(ProductPictureService pictures, ProductService products, ProductSync productSync,
            ImportMappings mappings, TransactionTemplate transaction) {
    }

    /**
     * A picture to fetch.
     *
     * @param fileName as Grocy names it; never a path here and never logged
     * @param attached the file it replaces, {@code null} for none
     * @param mappingId where the picture of this product of Grocy is noted, {@code null} for nowhere yet
     * @param missedTurn when an earlier run last could not fetch this file for a reason that can pass, else
     *     {@code null}
     */
    record Picture(SourceRef ref, String fileName, long productId, @Nullable Long attached,
            @Nullable Long mappingId, @Nullable Long missedTurn) {
    }

    PictureTransfer(GrocyClient grocy, Services services) {
        this.grocy = grocy;
        this.services = services;
    }

    /** Announces the pictures to be fetched, before the first one is. */
    void expect(int pictures, long lastTurn) {
        waiting = pictures;
        lastMissedTurn = lastTurn;
    }

    /**
     * Fetches and attaches a picture.
     *
     * @return {@code false} when that was not possible; the report says why
     * @throws GrocyFailure when Grocy does not answer any more
     */
    boolean isDone(Picture picture, StageReport report) {
        if (timeouts >= MAX_TIMEOUTS) {
            return false;
        }
        waiting--;
        byte[] content = fetched(picture, report);
        PreparedPicture prepared = content == null ? null : prepared(picture, content, report);
        return prepared != null && isAttached(picture, prepared, report);
    }

    private byte @Nullable [] fetched(Picture picture, StageReport report) {
        byte[] content;
        try {
            content = grocy.productPicture(picture.fileName());
        } catch (GrocyFailure failure) {
            if (isAboutThePicture(failure)) {
                failuresInARow = 0;
                sayMissing(picture, failure, report);
                return null;
            }
            sayNotRead(picture, failure, report);
            if (canPass(failure)) {
                noteMissed(picture); // first of all: asked for the same ones again, Grocy could hang in every run
            }
            failuresInARow++;
            if (failuresInARow >= MAX_FAILURES_IN_A_ROW) {
                grocy.systemInfo(); // fails when it is Grocy and not these pictures
                failuresInARow = 0;
            }
            countTimeout(failure, report);
            return null;
        }
        failuresInARow = 0;
        if (content.length == 0) {
            report.say(picture.ref(), ImportMessageCode.PICTURE_EMPTY);
            return null;
        }
        return content;
    }

    private void noteMissed(Picture picture) {
        lastMissedTurn++;
        services.transaction().executeWithoutResult(transaction ->
                services.mappings().saveMissed(picture, lastMissedTurn));
    }

    private void countTimeout(GrocyFailure failure, StageReport report) {
        if (failure.status() != GrocyConnectionStatus.TIMEOUT) {
            return;
        }
        timeouts++;
        if (timeouts == MAX_TIMEOUTS && waiting > 0) {
            report.say(ImportEntity.PICTURE, ImportMessageCode.PICTURES_NOT_FETCHED, ImportArgument.number(timeouts),
                    ImportArgument.number(waiting));
        }
    }

    /** Whether the same request can succeed another time: no complete answer, "later", or an error of the server. */
    private static boolean canPass(GrocyFailure failure) {
        return failure.status() == GrocyConnectionStatus.TIMEOUT
                || failure.status() == GrocyConnectionStatus.UNREACHABLE
                || failure.httpStatus() != null && (NOT_NOW.contains(failure.httpStatus())
                        || failure.httpStatus() >= HttpStatus.INTERNAL_SERVER_ERROR.value());
    }

    /** Whether Grocy has answered, about this file. */
    private static boolean isAboutThePicture(GrocyFailure failure) {
        return failure.status() == GrocyConnectionStatus.TOO_LARGE
                || failure.httpStatus() != null && NO_SUCH_FILE.contains(failure.httpStatus());
    }

    private static void sayMissing(Picture picture, GrocyFailure failure, StageReport report) {
        if (failure.status() == GrocyConnectionStatus.TOO_LARGE) {
            sayTooLarge(picture, report);
        } else {
            report.say(picture.ref(), ImportMessageCode.PICTURE_NOT_FOUND);
        }
    }

    private static void sayNotRead(Picture picture, GrocyFailure failure, StageReport report) {
        if (failure.status() == GrocyConnectionStatus.TIMEOUT && picture.missedTurn() != null) {
            report.say(picture.ref(), ImportMessageCode.PICTURE_NOT_IN_TIME_AGAIN);
        } else if (failure.httpStatus() == null) {
            report.say(picture.ref(), ImportMessageCode.PICTURE_NOT_READ, ImportArgument.label(failure.status()));
        } else {
            report.say(picture.ref(), ImportMessageCode.PICTURE_NOT_DELIVERED,
                    ImportArgument.number(failure.httpStatus()));
        }
    }

    private static void sayTooLarge(Picture picture, StageReport report) {
        report.say(picture.ref(), ImportMessageCode.PICTURE_TOO_LARGE,
                ImportArgument.number(FileService.MAX_SIZE_BYTES / BYTES_PER_MEBIBYTE));
    }

    /** The one way a picture is decoded; while others are decoded it is tried once more. */
    private @Nullable PreparedPicture prepared(Picture picture, byte[] content, StageReport report) {
        try {
            try {
                return services.pictures().prepare(content);
            } catch (ConflictException busy) {
                pause();
                return services.pictures().prepare(content);
            }
        } catch (ConflictException stillBusy) {
            report.say(picture.ref(), ImportMessageCode.PICTURE_NOT_DECODED_IN_TIME);
        } catch (FileTooLargeException tooLarge) {
            sayTooLarge(picture, report);
        } catch (ValidationException refused) {
            report.say(picture.ref(), ImportMessageCode.PICTURE_REFUSED,
                    ImportArgument.rule(refused.getViolations().getFirst()));
        }
        return null;
    }

    /** @throws CancellationException when the application stops */
    private static void pause() {
        try {
            Thread.sleep(PAUSE);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new CancellationException("The application stops");
        }
    }

    private boolean isAttached(Picture picture, PreparedPicture prepared, StageReport report) {
        try {
            return Boolean.TRUE.equals(services.transaction()
                    .execute(transaction -> attached(picture, prepared, report)));
        } catch (NotFoundException | ConflictException changed) {
            report.say(picture.ref(), ImportMessageCode.PICTURE_PRODUCT_CHANGED);
        } catch (RuntimeException failure) {
            if (ConcurrencyFailures.classify(failure).isEmpty()) {
                throw failure;
            }
            report.say(picture.ref(), ImportMessageCode.PICTURE_PRODUCT_CHANGED);
        }
        return false;
    }

    /** Much time can have passed since the plan: whatever else changed about the product, only its picture counts. */
    private boolean attached(Picture picture, PreparedPicture prepared, StageReport report) {
        Optional<ProductPicture> now = services.productSync().findPicture(picture.productId());
        if (now.isEmpty()) {
            report.say(picture.ref(), ImportMessageCode.PICTURE_PRODUCT_CHANGED);
            return false;
        }
        if (!Objects.equals(now.get().pictureFileId(), picture.attached())) {
            report.say(picture.ref(), ImportMessageCode.PICTURE_OF_USER);
            return false;
        }
        Long file = services.products().attachPicture(picture.productId(), now.get().version(), prepared)
                .pictureFileId();
        services.mappings().savePicture(picture, Objects.requireNonNull(file, "just attached"));
        return true;
    }
}
