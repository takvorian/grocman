package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.common.domain.StartupAttempts;
import de.tiktak.grocman.common.text.InstallationLanguage;
import de.tiktak.grocman.label.persistence.LabelFormatRepository;
import de.tiktak.grocman.masterdata.domain.ShippedDataMarkers;
import de.tiktak.grocman.masterdata.domain.ShippedDataSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Shipped label formats (FM-QR-5, Q-I18N-7), run at every start: created together with the marker
 * {@link ShippedDataSet#LABEL_FORMATS} in one transaction, once. Renamed formats keep their names and deleted ones do
 * not come back. Of several instances installing at once, only one can commit the marker; the others try again
 * ({@link StartupAttempts}) and find it.
 */
@Service
public class LabelFormatsBootstrap {

    private static final Logger LOG = LoggerFactory.getLogger(LabelFormatsBootstrap.class);

    private final ShippedDataMarkers shippedData;
    private final LabelFormatRepository formats;
    private final InstallationLanguage installationLanguage;
    private final StartupAttempts attempts;

    LabelFormatsBootstrap(ShippedDataMarkers shippedData, LabelFormatRepository formats,
            InstallationLanguage installationLanguage, StartupAttempts attempts) {
        this.shippedData = shippedData;
        this.formats = formats;
        this.installationLanguage = installationLanguage;
        this.attempts = attempts;
    }

    /** @throws IllegalStateException when the data is neither there nor could be created */
    public void initialize() {
        attempts.run("the shipped label formats", this::createOnFirstInstallation);
    }

    private void createOnFirstInstallation() {
        if (!shippedData.markCreated(ShippedDataSet.LABEL_FORMATS)) {
            return;
        }
        for (ShippedLabelFormat shipped : ShippedLabelFormat.values()) {
            formats.save(LabelFormat.shipped(new LabelFormatDraft(installationLanguage.text(shipped.nameKey()),
                    shipped.spec(), true)));
        }
        formats.flush();
        LOG.info("Created the shipped label formats in the installation language {}",
                installationLanguage.locale().toLanguageTag());
    }
}
