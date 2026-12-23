package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-BC-6, FM-P-9: which addresses outbound requests may reach. */
class AddressRulesTest {

    private static boolean permitted(String address, NetworkScope scope) throws Exception {
        return AddressRules.isPermitted(InetAddress.getByName(address), scope);
    }

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "127.1.2.3", "0.0.0.0", "169.254.169.254", "224.0.0.1", "255.255.255.255",
            "192.0.2.1", "198.18.0.1", "::1", "::", "fe80::1", "ff02::1", "2001:db8::1", "2001::1", "::ffff:127.0.0.1",
            "64:ff9b::7f00:1", "64:ff9b::a9fe:a9fe", "2002:7f00:1::", "::7f00:1", "fec0::1"})
    void thisMachineLinkLocalAndReservedAddresses_areNeverReached(String address) throws Exception {
        assertThat(permitted(address, NetworkScope.PUBLIC)).isFalse();
        assertThat(permitted(address, NetworkScope.HOME_NETWORK)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.10", "100.64.0.1", "fd00::1",
            "::ffff:192.168.1.10", "64:ff9b::c0a8:10a", "2002:c0a8:10a::"})
    void theHomeNetwork_isReachedOnlyForAServiceAnAdministratorConfigured(String address) throws Exception {
        assertThat(permitted(address, NetworkScope.PUBLIC)).isFalse();
        assertThat(permitted(address, NetworkScope.HOME_NETWORK)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"213.36.253.214", "172.32.0.1", "192.167.1.1", "2a00:1450:4001:80b::200e",
            "64:ff9b::d524:fdd6"})
    void publicAddresses_areAlwaysReached(String address) throws Exception {
        assertThat(permitted(address, NetworkScope.PUBLIC)).isTrue();
        assertThat(permitted(address, NetworkScope.HOME_NETWORK)).isTrue();
    }
}
