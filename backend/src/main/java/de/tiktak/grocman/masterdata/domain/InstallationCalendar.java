package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.setting.domain.SettingsService;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

/** The present day in the time zone of the installation (Q-NF-5). */
@Component
class InstallationCalendar {

    private final Clock clock;
    private final SettingsService settings;

    InstallationCalendar(Clock clock, SettingsService settings) {
        this.clock = clock;
        this.settings = settings;
    }

    LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), settings.timeZone());
    }
}
