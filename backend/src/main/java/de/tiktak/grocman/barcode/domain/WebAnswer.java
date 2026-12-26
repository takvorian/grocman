package de.tiktak.grocman.barcode.domain;

import org.jspecify.annotations.Nullable;

/**
 * The answer of another server.
 *
 * @param retryAfter the header {@code Retry-After} as sent
 */
public record WebAnswer(int status, byte[] body, @Nullable String retryAfter) {
}
