package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.barcode.domain.WebCall;
import de.tiktak.grocman.common.json.ExternalJson;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.testsupport.SettingsReplacedWhileRead;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** W26.2, Q-SEC-9: which key goes to which address. */
class GrocyAccessTest {

    private static final String OTHER_ADDRESS = "http://other.example.org";
    private static final String OTHER_KEY = "KeyOfTheOtherGrocy";

    private final FakeGrocy grocy = new FakeGrocy();

    @Test // Q-SEC-9: address and key are replaced while they are read; no key goes to the address of the other
    void replacedSettings_neverSendAKeyToTheOtherAddress() {
        SettingsService settings = SettingsReplacedWhileRead.of(
                Map.of(GrocySettings.ADDRESS, FakeGrocy.ADDRESS, GrocySettings.API_KEY, FakeGrocy.KEY),
                Map.of(GrocySettings.ADDRESS, OTHER_ADDRESS, GrocySettings.API_KEY, OTHER_KEY));
        GrocyAccess access = new GrocyAccess(grocy, settings, new ExternalJson());

        access.check();
        assertSent(grocy.requests().getFirst(), FakeGrocy.ADDRESS, FakeGrocy.KEY);

        grocy.movesTo(OTHER_ADDRESS);
        access.check();
        assertSent(grocy.requests().getLast(), OTHER_ADDRESS, OTHER_KEY);
    }

    private static void assertSent(WebCall request, String address, String key) {
        assertThat(request.address().toString()).startsWith(address + "/api/");
        assertThat(request.headers()).containsEntry("GROCY-API-KEY", key);
    }
}
