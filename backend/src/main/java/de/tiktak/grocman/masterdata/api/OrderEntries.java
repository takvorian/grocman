package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.RecordVersion;
import java.util.List;

/** Maps the entries of order requests. */
final class OrderEntries {

    private OrderEntries() {
    }

    static List<RecordVersion> toOrder(List<RecordOrderEntry> entries) {
        return entries.stream().map(entry -> new RecordVersion(entry.id(), entry.version())).toList();
    }
}
