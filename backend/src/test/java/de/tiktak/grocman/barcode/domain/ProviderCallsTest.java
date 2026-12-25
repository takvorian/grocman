package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Failed;
import de.tiktak.grocman.testsupport.MutableClock;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** FM-BC-1, FM-BC-3, Q-SEC-9: a built-in service is one class, and its defects stop nothing. */
@ExtendWith(OutputCaptureExtension.class)
class ProviderCallsTest {

    private final ProviderCalls calls = new ProviderCalls(
            new RequestBudget(new MutableClock(Instant.parse("2026-12-23T10:00:00Z"))));

    /** The least a built-in service consists of. */
    private static final class Broken implements BarcodeLookupProvider {

        @Override
        public String identifier() {
            return "broken";
        }

        @Override
        public String displayName() {
            return "Broken";
        }

        @Override
        public ProviderAnswer lookup(String barcode, ProviderAccess access) {
            throw new IllegalStateException("https://example.org/?key=" + access.key());
        }
    }

    private static ReadyProvider ready(BarcodeLookupProvider provider, boolean lacksSecret, String address) {
        return new ReadyProvider(1, 0, "x", provider, new ProviderAccess("ua", Duration.ofSeconds(1), "s3cret"),
                lacksSecret, address);
    }

    @Test
    void aDefect_isAFailureAndItsMessageIsNotLogged(CapturedOutput output) {
        assertThat(calls.ask(ready(new Broken(), false, ""), "1").outcome())
                .isEqualTo(new Failed(LookupFailure.NOT_READABLE));
        assertThat(output).contains("java.lang.IllegalStateException").doesNotContain("s3cret");
    }

    @Test // Q-SEC-9: a secret that no longer decrypts counts as missing
    void aServiceWithoutItsKey_isNotAsked() {
        assertThat(calls.ask(ready(new Broken(), true, ""), "1").outcome())
                .isEqualTo(new Failed(LookupFailure.KEY_MISSING));
    }

    @Test
    void aServiceThatNamesNothingElse_hasNoLimitsAndLicences() {
        Broken broken = new Broken();

        assertThat(broken.needsKey()).isFalse();
        assertThat(broken.family()).isEqualTo("broken");
        assertThat(broken.requestsPerMinute()).isZero();
        assertThat(broken.dataLicence()).isNull();
        assertThat(broken.pictureLicence()).isNull();
        assertThat(broken.pictureHosts()).isEqualTo(Set.of());
    }

    @Test // Q-SEC-9
    void theAccess_hidesItsKey() {
        assertThat(ready(new Broken(), false, "").toString()).doesNotContain("s3cret");
    }

    @Test // D34 (g): in the home network only the configured server itself
    void aPictureOfAConfiguredService_mayComeFromItsOwnServer() {
        ReadyProvider own = ready(new Broken(), false, "http://192.168.1.10:8080/{barcode}");

        assertThat(PictureSource.scope(URI.create("http://192.168.1.10:8080/a.jpg"), own))
                .isEqualTo(Optional.of(NetworkScope.HOME_NETWORK));
        assertThat(PictureSource.scope(URI.create("http://192.168.1.10/a.jpg"), own))
                .isEqualTo(Optional.of(NetworkScope.PUBLIC));
        assertThat(PictureSource.scope(URI.create("http://192.168.1.1/a.jpg"), ready(new Broken(), false, "")))
                .isEqualTo(Optional.of(NetworkScope.PUBLIC));
    }
}
