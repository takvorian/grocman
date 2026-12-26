package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.stock.domain.BookingSource;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The source of a booking request (FM-BK-1). A web session is {@code WEB} and an access token {@code API}, whatever the
 * client says; only a token request may say that it comes from the app.
 */
@Component
public class BookingSources {

    /** The request header with which the app names itself. */
    static final String CLIENT_HEADER = "X-Grocman-Client";

    private final CurrentUser currentUser;

    public BookingSources(CurrentUser currentUser) {
        this.currentUser = currentUser;
    }

    /** @param client value of the header {@value #CLIENT_HEADER} */
    BookingSource of(@Nullable String client) {
        if (currentUser.accessTokenId().isEmpty()) {
            return BookingSource.WEB;
        }
        return BookingSource.ANDROID.name().equals(client) ? BookingSource.ANDROID : BookingSource.API;
    }
}
