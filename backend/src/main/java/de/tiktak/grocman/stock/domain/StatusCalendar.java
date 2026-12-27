package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.setting.domain.SettingsService;
import org.springframework.stereotype.Component;

/** The {@link StatusRules} of the present day of the installation (Q-NF-5) with the lead times of the settings. */
@Component
class StatusCalendar {

    private final InstallationCalendar calendar;
    private final SettingsService settings;

    StatusCalendar(InstallationCalendar calendar, SettingsService settings) {
        this.calendar = calendar;
        this.settings = settings;
    }

    StatusRules rules() {
        return new StatusRules(calendar.today(), settings.value(StatusSettings.BEST_BEFORE_LEAD_DAYS),
                settings.value(StatusSettings.USE_BY_LEAD_DAYS), settings.value(StatusSettings.CHILL_LEAD_DAYS));
    }

    /** Likewise, with {@code days} in place of both lead times before a due date. */
    StatusRules rules(int days) {
        return new StatusRules(calendar.today(), days, days, settings.value(StatusSettings.CHILL_LEAD_DAYS));
    }
}
