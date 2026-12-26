package de.tiktak.grocman.barcode.domain;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * The addresses outbound requests may connect to. Checked is the address a host name resolved to, at the moment of the
 * connection ({@link HttpWebRequests}), so neither a name that points into the own network nor one that changes its
 * address between check and connection gets through.
 */
final class AddressRules {

    /** This network, this machine, link-local, protocol assignments, documentation, benchmarks, multicast, reserved. */
    private static final List<Range> NEVER_V4 = ranges("0.0.0.0/8", "127.0.0.0/8", "169.254.0.0/16", "192.0.0.0/24",
            "192.0.2.0/24", "198.18.0.0/15", "198.51.100.0/24", "203.0.113.0/24", "224.0.0.0/4", "240.0.0.0/4");
    /**
     * Addresses at which cloud hosts serve machines their credentials or settings, outside the ranges above. In the
     * public range: Azure (platform host). In the shared range: Alibaba Cloud.
     */
    private static final List<Range> CLOUD_HOSTS_V4 = ranges("168.63.129.16/32", "100.100.100.200/32");
    /**
     * The same, all in the range of home networks: AWS (metadata, containers, DNS), Google, Oracle, Scaleway, Akamai.
     */
    private static final List<Range> CLOUD_HOSTS_V6 = ranges("fd00:ec2::/32", "fd20:ce::254/128",
            "fd00:c1::a9fe:a9fe/128", "fd00:42::42/128", "fd00:a9fe:a9fe::1/128");
    /** Private networks and the shared address space of providers (also used by VPNs such as Tailscale). */
    private static final List<Range> HOME_V4 = ranges("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16",
            "100.64.0.0/10");
    /** The only IPv6 addresses given out for the internet; everything else is refused unless listed. */
    private static final Range PUBLIC_V6 = Range.of("2000::/3");
    /** Teredo (hides an IPv4 address), documentation. */
    private static final List<Range> NEVER_V6 = ranges("2001::/32", "2001:db8::/32", "3fff::/20");
    private static final Range HOME_V6 = Range.of("fc00::/7");
    private static final Range NAT64 = Range.of("64:ff9b::/96");
    private static final int NAT64_IPV4_OFFSET = 12;
    private static final Range SIX_TO_FOUR = Range.of("2002::/16");
    private static final int SIX_TO_FOUR_IPV4_OFFSET = 2;
    private static final int IPV4_BYTES = 4;

    private AddressRules() {
    }

    static boolean isPermitted(InetAddress address, NetworkScope scope) {
        byte[] bytes = address.getAddress();
        return address instanceof Inet4Address ? isPermittedV4(bytes, scope) : isPermittedV6(bytes, scope);
    }

    private static boolean isPermittedV4(byte[] bytes, NetworkScope scope) {
        return !contains(NEVER_V4, bytes) && !contains(CLOUD_HOSTS_V4, bytes)
                && (scope == NetworkScope.HOME_NETWORK || !contains(HOME_V4, bytes));
    }

    private static boolean isPermittedV6(byte[] bytes, NetworkScope scope) {
        if (NAT64.contains(bytes)) {
            return isPermittedV4(embedded(bytes, NAT64_IPV4_OFFSET), scope);
        }
        if (SIX_TO_FOUR.contains(bytes)) {
            return isPermittedV4(embedded(bytes, SIX_TO_FOUR_IPV4_OFFSET), scope);
        }
        return PUBLIC_V6.contains(bytes) && !contains(NEVER_V6, bytes)
                || scope == NetworkScope.HOME_NETWORK && HOME_V6.contains(bytes)
                        && !contains(CLOUD_HOSTS_V6, bytes);
    }

    private static byte[] embedded(byte[] bytes, int offset) {
        return Arrays.copyOfRange(bytes, offset, offset + IPV4_BYTES);
    }

    private static boolean contains(List<Range> ranges, byte[] address) {
        return ranges.stream().anyMatch(range -> range.contains(address));
    }

    private static List<Range> ranges(String... ranges) {
        return Stream.of(ranges).map(Range::of).toList();
    }

    /** The addresses that share the first {@code bits} bits of {@code start}. */
    private static final class Range {

        private final byte[] start;
        private final int bits;

        private Range(byte[] start, int bits) {
            this.start = start;
            this.bits = bits;
        }

        static Range of(String notation) {
            String[] parts = notation.split("/");
            try {
                return new Range(InetAddress.getByName(parts[0]).getAddress(), Integer.parseInt(parts[1]));
            } catch (UnknownHostException notAnAddress) {
                throw new IllegalArgumentException(notation, notAnAddress);
            }
        }

        boolean contains(byte[] address) {
            for (int bit = 0; bit < bits; bit++) {
                int mask = 1 << (Byte.SIZE - 1 - bit % Byte.SIZE);
                if ((address[bit / Byte.SIZE] & mask) != (start[bit / Byte.SIZE] & mask)) {
                    return false;
                }
            }
            return true;
        }
    }
}
