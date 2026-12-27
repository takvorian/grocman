package de.tiktak.grocman.notification.domain;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.util.regex.Pattern;

/** What the name of a mail server may look like (FM-SET). Only the text is checked: no name server is asked. */
final class MailHosts {

    private static final String LABEL = "[A-Za-z0-9_](?:[A-Za-z0-9_-]{0,61}[A-Za-z0-9_])?";
    private static final Pattern NAME = Pattern.compile(LABEL + "(?:\\." + LABEL + ")*\\.?");
    /** A name whose last part is a number can only be an IPv4 address; some systems read {@code 0x7f} as one. */
    private static final Pattern ENDS_WITH_NUMBER = Pattern.compile("(?:.*\\.)?(?:\\d+|0[xX][0-9A-Fa-f]*)\\.?");
    private static final Pattern FOUR_NUMBERS = Pattern.compile("\\d{1,3}(?:\\.\\d{1,3}){3}");
    private static final String IPV6_SEPARATOR = ":";
    /** Brackets belong to a web address; {@code %} names a network interface, another one on every machine. */
    private static final Pattern IPV6_WITH_MORE = Pattern.compile(".*[\\[\\]%].*");

    private MailHosts() {
    }

    /**
     * A host name, an IPv4 or an IPv6 address; neither port nor protocol. Other letters than ASCII only as
     * {@code xn--…}.
     */
    static boolean isValid(String host) {
        try {
            if (host.contains(IPV6_SEPARATOR)) {
                Inet6Address.ofLiteral(host);
                return !IPV6_WITH_MORE.matcher(host).matches();
            }
            if (ENDS_WITH_NUMBER.matcher(host).matches()) {
                Inet4Address.ofLiteral(host);
                return FOUR_NUMBERS.matcher(host).matches();
            }
            return NAME.matcher(host).matches();
        } catch (IllegalArgumentException noAddress) {
            return false;
        }
    }
}
