package de.tiktak.grocman.setting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import de.tiktak.grocman.setting.persistence.DatabaseInfoReader;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.info.BuildProperties;

/** API-SYS: the system information. */
class SystemInfoServiceTest {

    @Test // M1-B0 (10): the server time has the stored precision (microseconds), not the clock's nanoseconds
    void serverTime_isTruncatedToMicroseconds() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-21T10:15:30.123456789Z"), ZoneOffset.UTC);
        DatabaseInfoReader database = mock(DatabaseInfoReader.class);
        doReturn(new DatabaseInfo("H2", "2")).when(database).read();
        SettingRepository repository = mock(SettingRepository.class);
        doReturn(List.of()).when(repository).findAllStored(anyString());
        SettingsService settings = new SettingsService(repository,
                new SettingRegistry(List.of(GeneralSettings.TIME_ZONE)),
                SecretCipher.forConfiguredKey("unit-test-key-0123456789abcdefghij", false));
        SystemInfoService service = new SystemInfoService(new BuildProperties(new Properties()), database, clock,
                settings);

        assertThat(service.systemInfo().serverTime()).isEqualTo(Instant.parse("2026-12-21T10:15:30.123456Z"));
    }
}
