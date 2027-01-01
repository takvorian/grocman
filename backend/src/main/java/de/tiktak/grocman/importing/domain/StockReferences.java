package de.tiktak.grocman.importing.domain;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * What the stock of Grocy refers to, in GrocMan: a run finds it saved, a preview of master data and stock together only
 * planned.
 *
 * @param products by their numbers in Grocy; one that is missing was not imported, or Grocy no longer has it
 * @param known every product of GrocMan an import has made of one of Grocy, by the number there, whatever has become of
 *     its row since
 * @param names what Grocy calls its products, by number
 * @param locationIds by the numbers of Grocy
 * @param locations every location there is after the import, by id
 * @param storeIds by the numbers of Grocy
 */
record StockReferences(Map<Long, StockedProduct> products, Map<Long, KnownProduct> known, Map<Long, String> names,
        Map<Long, Long> locationIds, Map<Long, Place> locations, Map<Long, Long> storeIds) {

    /**
     * A product of Grocy as the product of GrocMan it is.
     *
     * @param unitId the unit of its stock in Grocy; {@code null}: that unit was not imported
     * @param unit what that unit is called
     */
    record StockedProduct(long id, String name, @Nullable Long unitId, String unit, long stockUnitId, String stockUnit,
            @Nullable Long defaultLocationId, boolean neverExpires, boolean freezable, boolean tracked) {
    }

    /** All that counts of a product Grocy says nothing about any more. */
    record KnownProduct(long id, String name) {
    }

    /** A location. */
    record Place(long id, String key, String name, boolean active, boolean freezer) {
    }

    /** As GrocMan calls it, else as Grocy does: that is all there is of one that was not imported. */
    String nameOf(long product) {
        StockedProduct imported = products.get(product);
        if (imported != null) {
            return imported.name();
        }
        KnownProduct before = known.get(product);
        if (before != null) {
            return before.name();
        }
        String name = names.get(product);
        return name == null || name.isEmpty() ? Long.toString(product) : name;
    }

    /** The product of GrocMan, also of one Grocy no longer has; {@code null}: none was imported. */
    @Nullable Long idOf(long product) {
        StockedProduct imported = products.get(product);
        KnownProduct before = known.get(product);
        return imported != null ? Long.valueOf(imported.id()) : before == null ? null : Long.valueOf(before.id());
    }

    /** The lowest number in Grocy of a product of GrocMan. */
    OptionalLong numberOf(long productId) {
        return Stream.concat(products.keySet().stream(), known.keySet().stream())
                .filter(number -> Objects.equals(idOf(number), productId)).mapToLong(Long::longValue).min();
    }

    /** Also one nobody may choose any more: what is stored there is there. */
    @Nullable Place location(long number) {
        Long id = locationIds.get(number);
        return id == null ? null : locations.get(id);
    }

    /** The default location of a product, if it can be chosen. */
    @Nullable Place defaultLocation(StockedProduct product) {
        Place place = product.defaultLocationId() == null ? null : locations.get(product.defaultLocationId());
        return place != null && place.active() ? place : null;
    }

    /** Those that can be chosen, by name. */
    List<Place> choices() {
        return sorted(locations.values());
    }

    private static List<Place> sorted(Collection<Place> places) {
        return places.stream().filter(Place::active).sorted(Comparator.comparing(Place::key)).toList();
    }
}
