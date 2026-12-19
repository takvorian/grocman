package de.tiktak.grocman.settings.domain;

import de.tiktak.grocman.settings.persistence.DatabaseInfoReader;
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

    /** The default time zone is the setting {@code general.timeZone} (Q-NF-5). */
    public SystemInfo systemInfo() {
        return new SystemInfo(buildProperties.getVersion(), databaseInfoReader.read(), clock.instant(),
                settings.timeZone());
    }
}
