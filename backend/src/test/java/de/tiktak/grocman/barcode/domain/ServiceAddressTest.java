package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.error.ErrorCodes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-BC-6, D34 (f): the address of a freely configured service. */
class ServiceAddressTest {

    @ParameterizedTest
    @ValueSource(strings = {"https://api.example.org/{barcode}", "http://192.168.1.10:8080/p?code={barcode}&k={key}",
            "HTTPS://example.org?c={barcode}"})
    void aCompleteAddress_isValid(String address) {
        assertThat(ServiceAddress.violation(address)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{barcode}", "api.example.org/{barcode}", "ftp://example.org/{barcode}",
            "https://{barcode}.example.org/", "https://example.org:{barcode}/", "https://{key}/{barcode}",
            "https://user:pw@example.org/{barcode}", "https://example.org/{barcode}#x", "https:///{barcode}",
            "https://example.org/{other}/{barcode}", "https://example.org/a b/{barcode}"})
    void anotherAddress_isInvalid(String address) {
        assertThat(ServiceAddress.violation(address)).contains(ErrorCodes.FIELD_SERVICE_ADDRESS_INVALID);
    }

    @Test
    void anAddressWithoutBarcode_isInvalid() {
        assertThat(ServiceAddress.violation("https://example.org/")).contains(
                ErrorCodes.FIELD_BARCODE_PLACEHOLDER_MISSING);
    }

    @Test // a key cannot add parameters or change the path
    void theKey_isPercentEncoded() {
        assertThat(ServiceAddress.fill("https://example.org/{barcode}?key={key}", "4006381333931", "a&b=c/../d é"))
                .hasToString("https://example.org/4006381333931?key=a%26b%3Dc%2F..%2Fd%20%C3%A9");
    }

    @Test
    void theOrigin_isSchemeHostAndPort() {
        assertThat(ServiceAddress.origin("HTTPS://API.example.org/{barcode}"))
                .isEqualTo(ServiceAddress.origin("https://api.example.org:443/other/{barcode}?k={key}"));
        assertThat(ServiceAddress.origin("http://example.org/{barcode}")).isEqualTo("http://example.org:80");
    }
}
