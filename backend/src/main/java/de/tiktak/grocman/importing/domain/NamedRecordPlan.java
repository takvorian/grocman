package de.tiktak.grocman.importing.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Decides what becomes of the named records of one kind (FM-IMP-1, FM-IMP-3): first which GrocMan record each of them
 * is, then what changes about it.
 *
 * <ul>
 *   <li>A record imported before stays the GrocMan record it became, whatever its name is now; only those that share
 *   one and are no longer called alike become records of their own ({@link #separate}).</li>
 *   <li>Another one is the GrocMan record of the same name, or a new one.</li>
 *   <li>Only records an import has created are changed; those that were there before are only mapped.</li>
 *   <li>Names are given out one by one, so that no save fails because of a name.</li>
 * </ul>
 */
final class NamedRecordPlan<D> {

    /** Holder of a name that a new record will have. */
    private static final long NEW = 0;

    private final NamedRecordAdapter<D> adapter;
    private final StageContext context;
    private final KnownOrigins known;
    private final Map<Long, StoredRecord<D>> storedById = new LinkedHashMap<>();
    private final Map<String, StoredRecord<D>> storedByName = new HashMap<>();
    private final Map<String, StoredRecord<D>> storedByOtherName = new HashMap<>();
    private final Map<Long, RecordTarget<D>> byGrocyId = new HashMap<>();
    private final List<RecordTarget<D>> targets = new ArrayList<>();
    private final Map<String, RecordTarget<D>> byLeaderName = new HashMap<>();
    private final Map<Long, RecordTarget<D>> byStoredId = new HashMap<>();
    /** The record each of them shared until now with others that have another name. */
    private final Map<GrocyRecord, RecordTarget<D>> separatedFrom = new HashMap<>();
    private final Map<String, Long> nameHolders = new HashMap<>();
    private final List<PlannedChange> changes = new ArrayList<>();

    NamedRecordPlan(NamedRecordAdapter<D> adapter, ImportMappings mappings, StageContext context) {
        this.adapter = adapter;
        this.context = context;
        this.known = mappings.of(ImportSource.GROCY, adapter.entity());
    }

    /** What each record of Grocy becomes, by its number there; after {@link #plan}. */
    Map<Long, RecordTarget<D>> targets() {
        return byGrocyId;
    }

    List<PlannedChange> plan(GrocyRecord.Table table) {
        for (StoredRecord<D> stored : adapter.stored()) {
            storedById.put(stored.id(), stored);
            storedByName.put(stored.key(), stored);
            if (stored.otherKey() != null) {
                storedByOtherName.putIfAbsent(stored.otherKey(), stored);
            }
            nameHolders.put(stored.key(), stored.id());
        }
        assign(table.records());
        planStored();
        planNew();
        sayGone(table);
        return changes;
    }

    private void sayGone(GrocyRecord.Table table) {
        long gone = known.goneInSource(table.numbers()::contains, storedById.keySet());
        if (gone > 0) {
            context.report().say(adapter.entity(), ImportMessageCode.GONE_IN_SOURCE, ImportArgument.number(gone));
        }
    }

    // --- Which record is which --------------------------------------------------------------------------------------

    private void assign(List<GrocyRecord> records) {
        Map<Long, List<GrocyRecord>> mapped = new LinkedHashMap<>();
        List<GrocyRecord> others = new ArrayList<>();
        for (GrocyRecord record : records) {
            ImportMapping mapping = known.of(record.ref());
            if (mapping != null && storedById.containsKey(mapping.getInternalId())) {
                mapped.computeIfAbsent(mapping.getInternalId(), id -> new ArrayList<>()).add(record);
            } else {
                others.add(record); // not imported yet, or deleted in GrocMan
            }
        }
        mapped.forEach((id, sharers) -> others.addAll(separate(storedById.get(id), sharers)));
        others.forEach(this::assignByName);
    }

    /**
     * Those that share one record of GrocMan: it stays with the one that is still called like it, else with the first.
     * With SKIP all keep it.
     *
     * @return those that are no longer called alike
     */
    private List<GrocyRecord> separate(StoredRecord<D> stored, List<GrocyRecord> sharers) {
        GrocyRecord keeper = sharers.stream().filter(record -> record.key().equals(stored.key())).findFirst()
                .or(() -> sharers.stream().filter(record -> stored.isCalled(record.key())).findFirst())
                .orElse(sharers.getFirst());
        RecordTarget<D> target = lead(keeper, stored);
        List<GrocyRecord> separated = new ArrayList<>();
        for (GrocyRecord record : sharers) {
            if (record == keeper) {
                continue;
            }
            if (context.behaviour() == ImportBehaviour.SKIP || record.key().equals(keeper.key())
                    || stored.isCalled(record.key())) {
                follow(target, record);
            } else {
                separatedFrom.put(record, target);
                separated.add(record);
            }
        }
        return separated;
    }

    private void assignByName(GrocyRecord record) {
        RecordTarget<D> sameName = byLeaderName.get(record.key());
        if (sameName != null) {
            follow(sameName, record);
            return;
        }
        StoredRecord<D> stored = storedByName.getOrDefault(record.key(), storedByOtherName.get(record.key()));
        RecordTarget<D> holder = stored == null ? null : byStoredId.get(stored.id());
        if (holder == null) {
            lead(record, stored);
        } else if (stored.isCalled(holder.leader().key())) {
            follow(holder, record);
        } else {
            lead(record, null); // the record of this name belongs to one that is called otherwise in Grocy now
        }
    }

    private RecordTarget<D> lead(GrocyRecord record, @Nullable StoredRecord<D> stored) {
        RecordTarget<D> target = new RecordTarget<>(record, stored);
        targets.add(target);
        byGrocyId.put(record.row().id(), target);
        byLeaderName.putIfAbsent(record.key(), target);
        if (stored != null) {
            byStoredId.put(stored.id(), target);
        }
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
            if (!known.isCreatedByImport(stored.id())) {
                context.report().say(target.leader().ref(), ImportMessageCode.RECOGNISED,
                        ImportArgument.text(stored.name()));
                add(target, Outcome.UNCHANGED, () -> { });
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
                nameHolders.remove(stored.key());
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
                leaveOut(target);
                continue;
            }
            D draft = adapter.created(target.leader(), context);
            add(target, Outcome.CREATED, () -> {
                if (draft == null) {
                    throw new IllegalStateException("A stage with a missing answer must not be carried out");
                }
                target.created(adapter.create(draft));
            });
        }
    }

    /** Its name is taken: no new record. One that shared a record until now keeps that. */
    private void leaveOut(RecordTarget<D> target) {
        nameTaken(target);
        target.giveUp();
        recordsOf(target).forEach(record -> {
            RecordTarget<D> before = separatedFrom.get(record);
            if (before != null) {
                byGrocyId.put(record.row().id(), before);
            }
            changes.add(PlannedChange.skipped(adapter.entity()));
        });
    }

    private Stream<GrocyRecord> recordsOf(RecordTarget<D> target) {
        return Stream.concat(Stream.of(target.leader()), target.followers().stream());
    }

    private void nameTaken(RecordTarget<D> target) {
        context.report().say(target.leader().ref(), ImportMessageCode.NAME_TAKEN,
                ImportArgument.text(target.leader().name()));
    }

    /** The change of the record itself and, for all that share it, the note where they came from. */
    private void add(RecordTarget<D> target, Outcome outcome, Runnable save) {
        StoredRecord<D> stored = target.stored();
        boolean ofImport = stored == null || known.isCreatedByImport(stored.id());
        recordsOf(target).forEach(this::saySeparated);
        changes.add(new PlannedChange(adapter.entity(), outcome, () -> {
            save.run();
            note(target.leader(), target, ofImport);
        }));
        Outcome ofFollowers = stored != null && ofImport && context.behaviour() == ImportBehaviour.SKIP
                ? Outcome.SKIPPED : Outcome.UNCHANGED;
        target.followers().forEach(record -> changes.add(new PlannedChange(adapter.entity(), ofFollowers,
                () -> note(record, target, ofImport))));
    }

    private void saySeparated(GrocyRecord record) {
        RecordTarget<D> before = separatedFrom.get(record);
        if (before != null) {
            context.report().say(record.ref(), ImportMessageCode.SEPARATED,
                    ImportArgument.text(before.leader().name()), ImportArgument.text(record.name()));
        }
    }

    private void note(GrocyRecord record, RecordTarget<D> target, boolean ofImport) {
        context.origins().note(known.of(record.ref()), ImportSource.GROCY, record.ref(), target.id(), ofImport);
    }
}
