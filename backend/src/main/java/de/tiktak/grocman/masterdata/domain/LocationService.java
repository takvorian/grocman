package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.persistence.LocationRepository;
import de.tiktak.grocman.masterdata.persistence.RecordFilters;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Storage locations (FM-L-1, W08.1–W08.3). */
@Service
public class LocationService {

    /** Field of the reorder request naming the locations in their new order. */
    public static final String ORDER_FIELD = "locations";
    /** Properties the list can be sorted by. */
    public static final Set<String> SORTABLE_FIELDS = Set.of("id", "name", "type", "sortOrder", "active");
    private static final String NAME_CONSTRAINT = "uk_location_normalized_name";
    private static final String TYPE_ATTRIBUTE = "type";

    private final LocationRepository locations;
    private final RecordUses uses;

    LocationService(LocationRepository locations, RecordUses uses) {
        this.locations = locations;
        this.uses = uses;
    }

    /**
     * One page of locations.
     *
     * @param text part of the name, ignoring case and accents; {@code null} for all
     * @param active only active or only inactive ones; {@code null} for all
     * @param type only locations of this type; {@code null} for all
     */
    @Transactional(readOnly = true)
    public Page<LocationView> list(@Nullable String text, @Nullable Boolean active, @Nullable LocationType type,
            Pageable pageable) {
        Page<Location> page = locations.findAll(RecordFilters.matching(text, active,
                Collections.singletonMap(TYPE_ATTRIBUTE, type)), pageable);
        Map<Long, UseCounts> counts = uses.count(RecordKind.LOCATION, page.map(Location::getId).getContent());
        return page.map(location -> LocationView.of(location, counts.get(location.getId())));
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the location does not exist */
    @Transactional(readOnly = true)
    public LocationView get(long id) {
        return view(NamedRecords.find(locations, id));
    }

    /**
     * Adds a location at the end of the order.
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 for an invalid name
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code NAME_NOT_UNIQUE}
     */
    @Transactional
    public LocationView create(LocationDraft draft) {
        NamedRecords.requireValidUniqueName(locations, draft.name(), null);
        Location location = new Location(draft, locations.maxSortOrder() + 1);
        return view(NamedRecords.saveAndFlush(locations, location, NAME_CONSTRAINT));
    }

    /**
     * Replaces name, description, type and active flag (W08.1, W08.2). Changing the type does not recalculate due
     * dates of existing stock (W08.2).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the location does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION},
     *     {@code NAME_NOT_UNIQUE}
     * @throws de.tiktak.grocman.common.error.ValidationException 400 for an invalid name
     */
    @Transactional
    public LocationView update(long id, long version, LocationDraft draft) {
        Location location = NamedRecords.find(locations, id);
        OptimisticLocking.verify(version, location);
        NamedRecords.requireValidUniqueName(locations, draft.name(), id);
        location.apply(draft);
        return view(NamedRecords.saveAndFlush(locations, location, NAME_CONSTRAINT));
    }

    /**
     * Deletes a location that nothing uses (W08.3).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the location does not exist
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}, or
     *     {@code LOCATION_IN_USE}: deactivate it instead
     */
    @Transactional
    public void delete(long id, long version) {
        Location location = NamedRecords.find(locations, id);
        OptimisticLocking.verify(version, location);
        NamedRecords.requireUnused(uses.count(RecordKind.LOCATION, id), ErrorCodes.LOCATION_IN_USE);
        NamedRecords.deleteAndFlush(locations, location, ErrorCodes.LOCATION_IN_USE);
    }

    /**
     * Sets the order of all locations at once (W08.1, drag to reorder).
     *
     * @param order every location exactly once, with the version the client read
     * @return all locations in the new order
     * @throws de.tiktak.grocman.common.error.ValidationException 400 as {@link Reordering#requireEveryOnce}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public List<LocationView> reorder(List<RecordVersion> order) {
        Map<Long, Location> current = locations.findAll().stream()
                .collect(Collectors.toMap(Location::getId, Function.identity()));
        List<Location> ordered = Reordering.apply(ORDER_FIELD, order, current);
        locations.flush();
        Map<Long, UseCounts> counts = uses.count(RecordKind.LOCATION, current.keySet());
        return ordered.stream().map(location -> LocationView.of(location, counts.get(location.getId()))).toList();
    }

    private LocationView view(Location location) {
        return LocationView.of(location, uses.count(RecordKind.LOCATION, location.getId()));
    }
}
