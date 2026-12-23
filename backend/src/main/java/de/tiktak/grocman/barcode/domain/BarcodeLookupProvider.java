package de.tiktak.grocman.barcode.domain;

import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A service that knows products by their barcode (FM-BC-1). A further built-in service is one class: a Spring component
 * implementing this interface. Its row in {@code barcode_provider} (activation, order, time limit, key) is created at
 * the next start ({@link BarcodeProvidersBootstrap}).
 */
public interface BarcodeLookupProvider {

    /** Stable and unique; stored with the settings of the service. */
    String identifier();

    /** The name of the service, a proper noun that is not translated. */
    String displayName();

    /** The needed setting: whether the service answers only with a key ({@link ProviderAccess#key}). */
    default boolean needsKey() {
        return false;
    }

    /**
     * Services with one catalogue behind them share a family: "not found" of one counts for all, and so do limits and
     * pauses (D34 (c)).
     */
    default String family() {
        return identifier();
    }

    /** Most requests per minute the service allows its whole family; 0 when it names no limit. */
    default int requestsPerMinute() {
        return 0;
    }

    /** The conditions its data are under; {@code null} when unknown. */
    default @Nullable Licence dataLicence() {
        return null;
    }

    /** The conditions its pictures are under; {@code null} when unknown. */
    default @Nullable Licence pictureLicence() {
        return null;
    }

    /** The servers its pictures come from (D34 (g)); empty: any server {@link PictureSource} admits. */
    default Set<String> pictureHosts() {
        return Set.of();
    }

    /**
     * Asks the service. Called outside any transaction. Never throws for what the service does: that is a
     * {@link LookupOutcome.Failed}.
     *
     * @param barcode digits with a right check digit (FM-BC-4)
     */
    ProviderAnswer lookup(String barcode, ProviderAccess access);
}
