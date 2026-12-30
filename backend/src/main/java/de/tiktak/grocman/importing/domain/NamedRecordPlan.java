package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Decides what becomes of the named records of one kind (FM-IMP-1, FM-IMP-3): first which GrocMan record each of them
 * is, then what changes about it. Names are given out one by one, so that no save fails because of a name.
 */
final class NamedRecordPlan<D> {

    /** Holder of a name that a new record will have. */
    private static final long NEW = 0;

    private final NamedRecordAdapter<D> adapter;
    private final ImportMappings mappings;
    private final StageContext context;
    private final Map<String, ImportMapping> known;
    private final Map<Long, RecordTarget<D>> byGrocyId = new HashMap<>();
    private final List<RecordTarget<D>> targets = new ArrayList<>();
    private final Map<String, Long> nameHolders = new HashMap<>();
    private final List<PlannedChange> changes = new ArrayList<>();

    NamedRecordPlan(NamedRecordAdapter<D> adapter, ImportMappings mappings, StageContext context) {
        this.adapter = adapter;
        this.mappings = mappings;
        this.context = context;
        this.known = mappings.of(ImportSource.GROCY, adapter.entity());
    }

    /** What each record of Grocy becomes, by its number there; after {@link #plan}. */
    Map<Long, RecordTarget<D>> targets() {
        return byGrocyId;
    }

    List<PlannedChange> plan(List<GrocyRecord> records) {
        List<StoredRecord<D>> stored = adapter.stored();
        stored.forEach(record -> nameHolders.put(UniqueNames.comparisonKey(record.name()), record.id()));
        assign(records, stored);
        planStored();
        planNew();
        return changes;
    }

    // --- Which record is which --------------------------------------------------------------------------------------

    private void assign(List<GrocyRecord> records, List<StoredRecord<D>> stored) {
        Map<Long, StoredRecord<D>> byId = stored.stream()
                .collect(Collectors.toMap(StoredRecord::id, Function.identity()));
        Map<Long, RecordTarget<D>> taken = new HashMap<>();
        List<GrocyRecord> unassigned = new ArrayList<>();
        for (GrocyRecord record : records) {
            ImportMapping mapping = known.get(record.ref().externalId());
            StoredRecord<D> mapped = mapping == null ? null : byId.get(mapping.getInternalId());
            RecordTarget<D> sharer = mapped == null ? null : taken.get(mapped.id());
            if (mapped == null || sharer != null && !sharer.leader().key().equals(record.key())) {
                unassigned.add(record); // not imported yet, deleted in GrocMan, or renamed apart in Grocy
            } else if (sharer != null) {
                follow(sharer, record);
            } else {
                taken.put(mapped.id(), lead(record, mapped));
            }
        }
        Map<String, RecordTarget<D>> byName = new LinkedHashMap<>();
        targets.forEach(target -> byName.putIfAbsent(target.leader().key(), target));
        for (GrocyRecord record : unassigned) {
            RecordTarget<D> sameName = byName.get(record.key());
            if (sameName != null) {
                follow(sameName, record);
                continue;
            }
            Long holder = nameHolders.get(record.key());
            StoredRecord<D> recognised = holder == null || taken.containsKey(holder) ? null : byId.get(holder);
            RecordTarget<D> target = lead(record, recognised);
            byName.put(record.key(), target);
            if (recognised != null) {
                taken.put(recognised.id(), target);
            }
        }
    }

    private RecordTarget<D> lead(GrocyRecord record, @Nullable StoredRecord<D> stored) {
        RecordTarget<D> target = new RecordTarget<>(record, stored);
        targets.add(target);
        byGrocyId.put(record.row().id(), target);
        return target;
    }

    private void follow(RecordTarget<D> target, GrocyRecord record) {
        target.followers().add(record);
        byGrocyId.put(record.row().id(), target);
        context.report().say(record.ref(), ImportMessageCode.MERGED_BY_NAME,
                ImportArgument.text(target.leader().name()), ImportArgument.text(target.leader().ref().externalId()));
    }

    // --- What changes ----------------------------------------------------------------------------------------------

    /** A record of GrocMan and the values the import gives it. */
    private record Update<D>(RecordTarget<D> target, StoredRecord<D> stored, D draft) {
    }

    private void planStored() {
        List<Update<D>> waiting = new ArrayList<>();
        for (RecordTarget<D> target : targets) {
            StoredRecord<D> stored = target.stored();
            if (stored == null) {
                continue;
            }
            if (context.behaviour() == ImportBehaviour.SKIP) {
                add(target, Outcome.SKIPPED, () -> { });
                continue;
            }
            D draft = adapter.merged(stored.draft(), target.leader(), context);
            if (draft.equals(stored.draft())) {
                add(target, Outcome.UNCHANGED, () -> { });
            } else {
                waiting.add(new Update<>(target, stored, draft));
            }
        }
        while (planNextUpdates(waiting)) {
            // a name given up by one record can be the one another waits for
        }
        for (Update<D> refused : waiting) {
            nameTaken(refused.target());
            add(refused.target(), Outcome.SKIPPED, () -> { });
        }
    }

    /** @return whether any of those waiting got its name */
    private boolean planNextUpdates(List<Update<D>> waiting) {
        boolean progress = false;
        for (Iterator<Update<D>> updates = waiting.iterator(); updates.hasNext();) {
            Update<D> update = updates.next();
            StoredRecord<D> stored = update.stored();
            String newKey = update.target().leader().key();
            Long holder = nameHolders.get(newKey);
            if (holder == null || holder == stored.id()) {
                nameHolders.remove(UniqueNames.comparisonKey(stored.name()));
                nameHolders.put(newKey, stored.id());
                add(update.target(), Outcome.UPDATED, () -> adapter.update(stored, update.draft()));
                updates.remove();
                progress = true;
            }
        }
        return progress;
    }

    private void planNew() {
        List<RecordTarget<D>> added = targets.stream().filter(target -> target.stored() == null)
                .sorted(Comparator.comparing(RecordTarget::leader, adapter.creationOrder())).toList();
        for (RecordTarget<D> target : added) {
            if (nameHolders.putIfAbsent(target.leader().key(), NEW) != null) {
                nameTaken(target);
                target.giveUp();
                changes.add(PlannedChange.skipped(adapter.entity()));
                target.followers().forEach(record -> changes.add(PlannedChange.skipped(adapter.entity())));
                continue;
            }
            D draft = adapter.created(target.leader(), byGrocyId, context);
            add(target, Outcome.CREATED, () -> {
                if (draft == null) {
                    throw new IllegalStateException("A stage with a missing answer must not be carried out");
                }
                target.created(adapter.create(draft));
            });
        }
    }

    private void nameTaken(RecordTarget<D> target) {
        context.report().say(target.leader().ref(), ImportMessageCode.NAME_TAKEN,
                ImportArgument.text(target.leader().name()));
    }

    /** The change of the record itself and, for all that share it, the note where they came from. */
    private void add(RecordTarget<D> target, Outcome outcome, Runnable save) {
        boolean created = outcome == Outcome.CREATED;
        changes.add(new PlannedChange(adapter.entity(), outcome, () -> {
            save.run();
            note(target.leader(), target, created);
        }));
        Outcome ofFollowers = context.behaviour() == ImportBehaviour.SKIP && !created ? Outcome.SKIPPED
                : Outcome.UNCHANGED;
        target.followers().forEach(record -> changes.add(new PlannedChange(adapter.entity(), ofFollowers,
                () -> note(record, target, created))));
    }

    private void note(GrocyRecord record, RecordTarget<D> target, boolean created) {
        mappings.note(known.get(record.ref().externalId()), ImportSource.GROCY, record.ref(), target.id(), created);
    }
}
