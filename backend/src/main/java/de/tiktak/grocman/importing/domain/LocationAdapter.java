package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.LocationDraft;
import de.tiktak.grocman.masterdata.domain.LocationService;
import de.tiktak.grocman.masterdata.domain.LocationType;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * FM-IMP-3, {@code locations}: Grocy knows freezers. Whether another location cools is asked for new ones only; the
 * answer is the user's and no later import changes it.
 */
@Component
class LocationAdapter implements NamedRecordAdapter<LocationDraft> {

    private final LocationService locations;

    LocationAdapter(LocationService locations) {
        this.locations = locations;
    }

    @Override
    public ImportEntity entity() {
        return ImportEntity.LOCATION;
    }

    @Override
    public List<StoredRecord<LocationDraft>> stored() {
        return MasterRecords.all(page -> locations.list(null, null, null, page)).stream()
                .map(view -> new StoredRecord<>(view.id(), view.version(), view.name(),
                        new LocationDraft(view.name(), view.description(), view.type(), view.active())))
                .toList();
    }

    @Override
    public LocationDraft merged(LocationDraft current, GrocyRecord record, StageContext context) {
        LocationType type = record.row().isUnreadable(GrocyRecord.FREEZER) ? current.type()
                : isFreezer(record) ? LocationType.FREEZER
                : current.type() == LocationType.FREEZER ? LocationType.NORMAL : current.type();
        return new LocationDraft(record.name(),
                record.description() == null ? current.description() : record.description(), type,
                record.activeOr(current.active()));
    }

    @Override
    public LocationDraft created(GrocyRecord record, StageContext context) {
        return new LocationDraft(record.name(), record.description(),
                isFreezer(record) ? LocationType.FREEZER : askedType(record, context), record.active());
    }

    /** Not required: without an answer it is an ordinary location. An unusable answer refuses the stage anyway. */
    private static LocationType askedType(GrocyRecord record, StageContext context) {
        String answer = context.answers().ask(ImportQuestion.choice(record, ImportQuestionCode.LOCATION_TYPE,
                ImportQuestion.choicesOf(LocationType.NORMAL, LocationType.COOLING), LocationType.NORMAL, false),
                context.report());
        return answer == null ? LocationType.NORMAL : LocationType.valueOf(answer);
    }

    private static boolean isFreezer(GrocyRecord record) {
        return record.row().flag(GrocyRecord.FREEZER, false);
    }

    @Override
    public boolean isActive(LocationDraft draft) {
        return draft.active();
    }

    @Override
    public long create(LocationDraft draft) {
        return locations.create(draft).id();
    }

    @Override
    public void update(StoredRecord<LocationDraft> stored, LocationDraft draft) {
        locations.update(stored.id(), stored.version(), draft);
    }
}
