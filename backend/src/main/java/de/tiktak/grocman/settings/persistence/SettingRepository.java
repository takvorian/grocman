package de.tiktak.grocman.settings.persistence;

import de.tiktak.grocman.settings.domain.Setting;
import de.tiktak.grocman.settings.domain.StoredSetting;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Rows of {@code setting} (FM-SET). */
public interface SettingRepository extends JpaRepository<Setting, Long> {

    /** Every row except the remembered views, as projection for the in-memory snapshot. */
    @Query("select new de.tiktak.grocman.settings.domain.StoredSetting(s.settingKey, s.settingValue, s.scope, s.userId)"
            + " from Setting s where s.settingKey not like :excludedPrefix")
    List<StoredSetting> findAllStored(String excludedPrefix);

    List<Setting> findByOwnerIdAndSettingKeyIn(long ownerId, Collection<String> keys);

    Optional<Setting> findByOwnerIdAndSettingKey(long ownerId, String key);

    long countByOwnerIdAndSettingKeyStartingWith(long ownerId, String prefix);
}
