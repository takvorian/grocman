package de.tiktak.grocman.setting.persistence;

import de.tiktak.grocman.setting.domain.Setting;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

/** Found by Spring Data through its name. */
class SettingVersionsImpl implements SettingVersions {

    private final EntityManager entityManager;

    SettingVersionsImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void raiseVersion(Setting row) {
        entityManager.lock(row, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
    }
}
