package de.tiktak.grocman.security.api;

/** Names and attributes of the cookies and the header of web sessions (Q-SEC-2); the only place they are defined. */
public final class SessionCookies {

    /** Session cookie: HttpOnly, SameSite=Strict, Secure on secure requests. */
    public static final String SESSION_COOKIE = "GROCMAN_SESSION";
    /** CSRF cookie, readable by the web client (also Swagger UI's default name). */
    public static final String CSRF_COOKIE = "XSRF-TOKEN";
    /** Header that repeats the value of {@link #CSRF_COOKIE} on state-changing requests. */
    public static final String CSRF_HEADER = "X-XSRF-TOKEN";
    /** Same-site policy of both cookies. */
    public static final String SAME_SITE = "Strict";
    /** Path of both cookies. */
    public static final String PATH = "/";

    private SessionCookies() {
    }
}
