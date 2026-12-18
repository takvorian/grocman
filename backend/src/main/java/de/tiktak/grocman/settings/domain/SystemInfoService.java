package de.tiktak.grocman.settings.domain;

import de.tiktak.grocman.settings.persistence.DatabaseInfoReader;
import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Service;

/** Collects the system information (API-SYS {@code GET /system/info}). */
@Service
public class SystemInfoService {

    private final BuildProperties buildProperties;
    private final DatabaseInfoReader databaseInfoReader;
    private final Clock clock;
    private final ZoneId defaultTimeZone;

    /**
     * @param defaultTimeZone Q-NF-5 default; becomes a setting stored in the database in the settings package
     */
    public SystemInfoService(BuildProperties buildProperties, DatabaseInfoReader databaseInfoReader, Clock clock,
            @Value("${grocman.default-time-zone}") ZoneId defaultTimeZone) {
        this.buildProperties = buildProperties;
        this.databaseInfoReader = databaseInfoReader;
        this.clock = clock;
        this.defaultTimeZone = defaultTimeZone;
    }

    public SystemInfo systemInfo() {
        return new SystemInfo(buildProperties.getVersion(), databaseInfoReader.read(), clock.instant(),
                defaultTimeZone);
    }
}
