package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.StartupAttempts;
import de.tiktak.grocman.common.text.InstallationLanguage;
import de.tiktak.grocman.masterdata.persistence.ShippedDataRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.util.EnumMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Shipped units and global conversions (FM-U-7, Q-I18N-7), run at every start.
 *
 * <p>First installation means: the data set {@link ShippedDataSet#UNITS} is not marked as created
 * ({@link ShippedData}). Then the marker, all {@link ShippedUnit}s, named in the installation language, and all
 * {@link ShippedConversion}s are created in one transaction. Afterwards they are user data: renamed units keep their
 * names, deleted units and conversions do not come back, whatever is left of them.
 *
 * <p>Instances starting at once on an empty database all try to create the data; the unique constraint of the marker
 * lets only one transaction commit. The others repeat their attempt ({@link StartupAttempts}), find the marker and
 * change nothing.
 */
@Service
public class UnitsBootstrap {

    private static final Logger LOG = LoggerFactory.getLogger(UnitsBootstrap.class);

    private final ShippedDataRepository shippedData;
    private final UnitRepository units;
    private final UnitConversionRepository conversions;
    private final InstallationLanguage installationLanguage;
    private final StartupAttempts attempts;

    UnitsBootstrap(ShippedDataRepository shippedData, UnitRepository units, UnitConversionRepository conversions,
            InstallationLanguage installationLanguage, StartupAttempts attempts) {
        this.shippedData = shippedData;
        this.units = units;
        this.conversions = conversions;
        this.installationLanguage = installationLanguage;
        this.attempts = attempts;
    }

    /**
     * Creates the shipped data at the first installation.
     *
     * @throws IllegalStateException when the data is neither there nor could be created (see {@link StartupAttempts})
     */
    public void initialize() {
        attempts.run("the shipped units", this::createOnFirstInstallation);
    }

    private void createOnFirstInstallation() {
        if (shippedData.existsByDataSet(ShippedDataSet.UNITS)) {
            return;
        }
        shippedData.saveAndFlush(new ShippedData(ShippedDataSet.UNITS));
        Map<ShippedUnit, Unit> created = new EnumMap<>(ShippedUnit.class);
        for (ShippedUnit shipped : ShippedUnit.values()) {
            created.put(shipped, units.save(Unit.shipped(shipped, draft(shipped))));
        }
        units.flush();
        for (ShippedConversion shipped : ShippedConversion.values()) {
            conversions.save(UnitConversion.global(created.get(shipped.from()), created.get(shipped.to()),
                    shipped.factor(), null));
        }
        conversions.flush();
        LOG.info("Created the shipped units in the installation language {}",
                installationLanguage.locale().toLanguageTag());
    }

    private UnitDraft draft(ShippedUnit shipped) {
        return new UnitDraft(installationLanguage.text(shipped.nameKey()),
                installationLanguage.text(shipped.pluralKey()), installationLanguage.text(shipped.abbreviationKey()),
                shipped.kind(), shipped.decimals(), null, true);
    }
}
