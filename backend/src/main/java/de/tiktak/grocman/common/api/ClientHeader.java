package de.tiktak.grocman.common.api;

/** The request header with which the app names itself (FM-BK-1); nothing but the display depends on it. */
public final class ClientHeader {

    public static final String NAME = "X-Grocman-Client";
    public static final String DESCRIPTION = "ANDROID: the booking gets the source ANDROID (FM-BK-1). Sent by the app; "
            + "it counts only together with an access token, any other value is ignored. Without it the source of a "
            + "token is API; a web session is always WEB.";

    private ClientHeader() {
    }
}
