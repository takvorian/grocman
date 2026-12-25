package de.tiktak.grocman.barcode.domain;

import org.jspecify.annotations.Nullable;

/**
 * One service asked during a lookup, so that the user sees why there is no suggestion.
 *
 * @param service its name
 * @param failure only with {@link AttemptResult#FAILED}
 * @param cached answered from the cache (FM-BC-3)
 */
public record LookupAttempt(String service, AttemptResult result, @Nullable LookupFailure failure, boolean cached) {

    static LookupAttempt of(String service, LookupOutcome outcome, boolean cached) {
        return switch (outcome) {
            case LookupOutcome.Found found -> new LookupAttempt(service, AttemptResult.FOUND, null, cached);
            case LookupOutcome.NotFound notFound ->
                    new LookupAttempt(service, AttemptResult.NOT_FOUND, null, cached);
            case LookupOutcome.Elsewhere elsewhere ->
                    new LookupAttempt(service, AttemptResult.OTHER_SERVICE, null, cached);
            case LookupOutcome.Failed failed ->
                    new LookupAttempt(service, AttemptResult.FAILED, failed.reason(), cached);
        };
    }
}
