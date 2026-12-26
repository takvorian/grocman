package de.tiktak.grocman.setting.persistence;

import de.tiktak.grocman.setting.domain.Setting;

/** The part of {@link SettingRepository} Spring Data cannot derive. */
public interface SettingVersions {

    /**
     * Raises the version of a row at once, although nothing in it changes. Waits for a concurrent change of the row and
     * then fails like one that comes second (optimistic lock).
     */
    void raiseVersion(Setting row);
}
