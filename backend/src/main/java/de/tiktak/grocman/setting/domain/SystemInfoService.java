package de.tiktak.grocman.setting.domain;

import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.setting.persistence.DatabaseInfoReader;
import java.time.Clock;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Service;

/** Collects the system information (API-SYS {@code GET /system/info}). */
@Service
public class SystemInfoService {

    private final BuildProperties buildProperties;
    private final DatabaseInfoReader databaseInfoReader;
    private final Clock clock;
    private final SettingsService settings;

    public SystemInfoService(BuildProperties buildProperties, DatabaseInfoReader databaseInfoReader, Clock clock,
            SettingsService settings) {
        this.buildProperties = buildProperties;
        this.databaseInfoReader = databaseInfoReader;
        this.clock = clock;
        this.settings = settings;
    }

    /**
     * The default time zone is the setting {@code general.timeZone} (Q-NF-5); the server time has the stored precision
     * (microseconds, {@link TimePrecision}) like every other instant of the API.
     */
    public SystemInfo systemInfo() {
        return new SystemInfo(buildProperties.getVersion(), databaseInfoReader.read(),
                TimePrecision.toStored(clock.instant()), settings.timeZone());
    }
}
