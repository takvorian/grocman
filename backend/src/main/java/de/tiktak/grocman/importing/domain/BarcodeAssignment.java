package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.StoredBarcode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-1, FM-P-4: which barcode of GrocMan each barcode of Grocy is, and which of them gets a code when several have
 * one that is the same for GrocMan. A barcode belongs to its product for good: only one at the same product is meant.
 */
final class BarcodeAssignment {

    private final Map<Long, StoredBarcode> stored;
    private final List<BarcodeTarget> targets;
    private final Map<Long, BarcodeTarget> byStoredId = new HashMap<>();

    /**
     * Who has a code that another barcode of Grocy cannot get.
     *
     * @param target {@code null}: a barcode of GrocMan that none of Grocy is
     */
    record Holder(@Nullable StoredBarcode stored, @Nullable BarcodeTarget target) {

        /** Its code: the one it gets, or the present one when it keeps that. */
        String code(String key) {
            return target != null && target.key().equals(key) ? target.code()
                    : Objects.requireNonNull(stored, "it has one of both").draft().barcode();
        }
    }

    /** @param targets usable ones, by ascending number in Grocy */
    BarcodeAssignment(List<BarcodeTarget> targets, Collection<StoredBarcode> barcodes, KnownOrigins known) {
        this.targets = targets;
        this.stored = barcodes.stream().collect(Collectors.toMap(StoredBarcode::id, Function.identity(),
                (one, other) -> one, LinkedHashMap::new));
        for (BarcodeTarget target : targets) {
            ImportMapping mapping = known.of(target.ref());
            assign(target, mapping == null ? null : stored.get(mapping.getInternalId()), known);
        }
        Map<String, StoredBarcode> byKey = barcodes.stream()
                .collect(Collectors.toMap(StoredBarcode::key, Function.identity()));
        targets.stream().filter(target -> target.stored() == null)
                .forEach(target -> assign(target, byKey.get(target.key()), known));
    }

    private void assign(BarcodeTarget target, @Nullable StoredBarcode barcode, KnownOrigins known) {
        if (barcode != null && barcode.productId() == target.product().id() && !byStoredId.containsKey(barcode.id())) {
            byStoredId.put(barcode.id(), target);
            target.is(barcode, known.isCreatedByImport(barcode.id()));
        }
    }

    /**
     * Gives out the codes: a barcode of GrocMan keeps the one it has; of the others the first in Grocy gets it. One
     * that cannot get its new code keeps the present one, which another may have counted on: then it is judged again.
     *
     * @param follows whether a barcode gets the code Grocy has
     * @return those that get none, with the one that has it
     */
    Map<BarcodeTarget, Holder> withoutCode(Predicate<BarcodeTarget> follows) {
        Map<BarcodeTarget, Holder> refused = new LinkedHashMap<>();
        List<BarcodeTarget> asking = new ArrayList<>(targets.stream().filter(follows)
                .filter(target -> target.stored() == null || !target.stored().key().equals(target.key())).toList());
        boolean settled = false;
        while (!settled) {
            Map<String, Holder> holders = present(asking);
            Set<BarcodeTarget> without = new HashSet<>();
            for (BarcodeTarget target : asking) {
                Holder holder = holders.putIfAbsent(target.key(), new Holder(target.stored(), target));
                if (holder != null) {
                    refused.put(target, holder);
                    without.add(target);
                }
            }
            asking.removeAll(without);
            settled = without.stream().allMatch(target -> target.stored() == null);
        }
        return refused;
    }

    /** Who has which code while {@code asking} give theirs up. */
    private Map<String, Holder> present(List<BarcodeTarget> asking) {
        Set<Long> givingUp = asking.stream().map(BarcodeTarget::stored).filter(Objects::nonNull)
                .map(StoredBarcode::id).collect(Collectors.toSet());
        return stored.values().stream().filter(barcode -> !givingUp.contains(barcode.id()))
                .collect(Collectors.toMap(StoredBarcode::key,
                        barcode -> new Holder(barcode, byStoredId.get(barcode.id())), (one, other) -> one,
                        HashMap::new));
    }
}
