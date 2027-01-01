package de.tiktak.grocman.importing.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Decides what becomes of the named records of one kind (FM-IMP-1, FM-IMP-3): first which GrocMan record each of them
 * is, then what changes about it.
 *
 * <ul>
 *   <li>A record imported before stays the GrocMan record it became, whatever its name is now; only those that share
 *   one an import created and are no longer called alike become records of their own ({@link #separate}).</li>
 *   <li>Another one is the GrocMan record of the same name, or a new one. When that record belongs to one that is
 *   called otherwise in Grocy now, it depends on whether the import gives it the other name: this is decided last
 *   ({@link #settle}).</li>
 *   <li>Only records an import has created are changed; those that were there before are only mapped.</li>
 *   <li>Names are given out one by one, so that no save fails because of a name.</li>
 * </ul>
 */
final class NamedRecordPlan<D> {

    private final NamedRecordAdapter<D> adapter;
    private final StageContext context;
    private final KnownOrigins known;
    private final Map<Long, StoredRecord<D>> storedById = new LinkedHashMap<>();
    private final Map<String, StoredRecord<D>> storedByName = new HashMap<>();
    private final Map<String, StoredRecord<D>> storedByOtherName = new HashMap<>();
    private final Map<Long, RecordTarget<D>> byGrocyId = new HashMap<>();
    private final Map<Long, GrocyRecord> recordsByGrocyId = new HashMap<>();
    private final List<RecordTarget<D>> targets = new ArrayList<>();
    private final Map<String, RecordTarget<D>> byLeaderName = new HashMap<>();
    private final Map<Long, RecordTarget<D>> byStoredId = new HashMap<>();
    /** The record each of them shared until now with others that have another name. */
    private final Map<GrocyRecord, RecordTarget<D>> separatedFrom = new HashMap<>();
    /** Those whose name a record of GrocMan has that belongs to one called otherwise in Grocy now. */
    private final List<GrocyRecord> undecided = new ArrayList<>();
    /** What the new records are created with, as far as it is known. */
    private final Map<RecordTarget<D>, D> createdDrafts = new HashMap<>();
    private final Map<String, Long> nameHolders = new HashMap<>();
    /** Records of GrocMan that get another name. */
    private final Set<Long> renamed = new HashSet<>();
    private final List<PlannedChange> changes = new ArrayList<>();

    NamedRecordPlan(NamedRecordAdapter<D> adapter, ImportMappings mappings, StageContext context) {
        this.adapter = adapter;
        this.context = context;
        this.known = mappings.of(ImportSource.GROCY, adapter.entity());
    }

    /** What a record of Grocy becomes; {@code null} when it is left out. After {@link #plan}. */
    @Nullable RecordTarget<D> target(long grocyId) {
        return byGrocyId.get(grocyId);
    }

    /** What all of them become, by their numbers in Grocy. After {@link #plan}. */
    Map<Long, RecordTarget<D>> targets() {
        return Map.copyOf(byGrocyId);
    }

    /**
     * The records of GrocMan by the numbers of Grocy after the import, as a later import finds them: also those whose
     * rows are gone or are left out this time. After {@link #plan}.
     */
    Map<Long, Long> idsAfterwards() {
        Map<Long, Long> ids = new HashMap<>(known.idsAmong(storedById.keySet()));
        byGrocyId.forEach((number, target) -> ids.put(number, target.id()));
        return ids;
    }

    /** {@code null} when it is left out. */
    @Nullable GrocyRecord record(long grocyId) {
        return recordsByGrocyId.get(grocyId);
    }

    /** Whether Grocy calls the record otherwise now than GrocMan calls the one it is. */
    boolean isCalledOtherwise(long grocyId) {
        RecordTarget<D> target = target(grocyId);
        GrocyRecord record = record(grocyId);
        return target != null && record != null && !target.isCalledLike(record);
    }

    /**
     * The values a record of GrocMan has before the import, or gets when it is created by it; {@code null} while a
     * question about it is not answered.
     */
    @Nullable D draftOf(long id) {
        StoredRecord<D> stored = storedById.get(id);
        return stored != null ? stored.draft() : targets.stream().filter(target -> target.id() == id)
                .map(createdDrafts::get).filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** What a record is called in GrocMan after the import. */
    String nameOf(long id) {
        return targets.stream().filter(target -> target.id() == id).map(RecordTarget::name).findFirst()
                .orElseGet(() -> Objects.requireNonNull(storedById.get(id), "a record of GrocMan").name());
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
        undecided.forEach(this::settle);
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
            recordsByGrocyId.put(record.row().id(), record);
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
     * All keep it with SKIP, and when no import created it: such a record is the counterpart of whatever was mapped to
     * it, and is never given another name.
     *
     * @return those that are no longer called alike
     */
    private List<GrocyRecord> separate(StoredRecord<D> stored, List<GrocyRecord> sharers) {
        GrocyRecord keeper = sharers.stream().filter(record -> record.key().equals(stored.key())).findFirst()
                .or(() -> sharers.stream().filter(record -> stored.isCalled(record.key())).findFirst())
                .orElse(sharers.getFirst());
        RecordTarget<D> target = lead(keeper, stored);
        boolean allKeepIt = context.behaviour() == ImportBehaviour.SKIP || !known.isCreatedByImport(stored.id());
        List<GrocyRecord> separated = new ArrayList<>();
        for (GrocyRecord record : sharers) {
            if (record == keeper) {
                continue;
            }
            if (allKeepIt || record.key().equals(keeper.key()) || stored.isCalled(record.key())) {
                follow(target, record);
            } else {
                separatedFrom.put(record, target);
                separated.add(record);
            }
        }
        return separated;
    }

    /** The name of a record of GrocMan counts more than an equal name in Grocy, and that more than an abbreviation. */
    private void assignByName(GrocyRecord record) {
        StoredRecord<D> stored = storedByName.get(record.key());
        RecordTarget<D> sameName = byLeaderName.get(record.key());
        if (stored != null && separatedFrom.containsKey(record)) {
            undecided.add(record); // an own record only if that name becomes free
            return;
        }
        if (stored == null && sameName != null) {
            follow(sameName, record);
            return;
        }
        if (stored == null) {
            stored = storedByOtherName.get(record.key());
        }
        RecordTarget<D> holder = stored == null ? null : byStoredId.get(stored.id());
        if (holder == null) {
            lead(record, stored);
        } else if (stored.isCalled(holder.leader().key())) {
            follow(holder, record);
        } else {
            undecided.add(record);
        }
    }

    /**
     * Once it is known which names the records of GrocMan keep: who has the name now is the record's counterpart too,
     * and when nobody has it any more, the record is a new one. One that shares a record already keeps that one while
     * its own name is taken, as a record does that shares with nobody.
     */
    private void settle(GrocyRecord record) {
        RecordTarget<D> before = separatedFrom.get(record);
        RecordTarget<D> holder = holderOf(record.key());
        if (before != null && (holder != null || nameHolders.containsKey(record.key()))) {
            nameTaken(record);
            byGrocyId.put(record.row().id(), before);
            changes.add(PlannedChange.skipped(adapter.entity()));
            return;
        }
        if (holder == null) {
            RecordTarget<D> sameName = byLeaderName.get(record.key());
            if (sameName == null) {
                lead(record, null);
            } else {
                follow(sameName, record);
                if (sameName.stored() != null) { // its own change is planned already, without this one
                    saySeparated(record);
                    addChange(record, sameName, Outcome.UNCHANGED);
                }
            }
            return;
        }
        if (holder.leader().key().equals(record.key())) {
            follow(holder, record);
            addChange(record, holder, Outcome.UNCHANGED);
        } else {
            byGrocyId.put(record.row().id(), holder);
            sayShared(record, holder);
            takeLead(record, holder);
        }
    }

    /**
     * A record of the import follows the row that is called like it, not the one that could not give it another name:
     * at once, or the next import of the same data would still change something.
     */
    private void takeLead(GrocyRecord record, RecordTarget<D> target) {
        StoredRecord<D> stored = target.stored();
        if (stored != null && isOfImport(target) && context.behaviour() == ImportBehaviour.UPDATE
                && isGivenName(stored, record.key())) {
            target.leadBy(record);
            D draft = adapter.merged(stored.draft(), record, context);
            if (!draft.equals(stored.draft())) {
                target.changed(record.name(), adapter.isActive(draft));
                addChange(record, target, Outcome.UPDATED, () -> adapter.update(stored, draft));
                return;
            }
        }
        addChange(record, target, Outcome.UNCHANGED);
    }

    private @Nullable RecordTarget<D> holderOf(String key) {
        Long byName = nameHolders.get(key);
        if (byName != null) {
            return byStoredId.get(byName);
        }
        StoredRecord<D> byOtherName = storedByOtherName.get(key);
        return byOtherName == null || renamed.contains(byOtherName.id()) ? null : byStoredId.get(byOtherName.id());
    }

    private void sayShared(GrocyRecord record, RecordTarget<D> holder) {
        StoredRecord<D> stored = holder.stored();
        context.report().say(record.ref(), ImportMessageCode.SHARED_WITH_RENAMED,
                ImportArgument.text(stored == null ? record.name() : stored.name()),
                ImportArgument.text(holder.leader().ref().externalId()),
                ImportArgument.text(holder.leader().name()));
    }

    private RecordTarget<D> lead(GrocyRecord record, @Nullable StoredRecord<D> stored) {
        RecordTarget<D> target = new RecordTarget<>(record, stored,
                stored == null ? record.active() : adapter.isActive(stored.draft()));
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
            nameTaken(refused.target().leader());
            add(refused.target(), Outcome.SKIPPED, () -> { });
        }
    }

    /** @return whether any of those waiting got its name */
    private boolean planNextUpdates(List<Update<D>> waiting) {
        boolean progress = false;
        for (Iterator<Update<D>> updates = waiting.iterator(); updates.hasNext();) {
            Update<D> update = updates.next();
            StoredRecord<D> stored = update.stored();
            GrocyRecord leader = update.target().leader();
            if (isGivenName(stored, leader.key())) {
                update.target().changed(leader.name(), adapter.isActive(update.draft()));
                add(update.target(), Outcome.UPDATED, () -> adapter.update(stored, update.draft()));
                updates.remove();
                progress = true;
            }
        }
        return progress;
    }

    /** Whether the record of GrocMan can have the name: it is its own from now on then. */
    private boolean isGivenName(StoredRecord<D> stored, String newKey) {
        Long holder = nameHolders.get(newKey);
        if (holder != null && holder != stored.id()) {
            return false;
        }
        nameHolders.remove(stored.key());
        nameHolders.put(newKey, stored.id());
        if (!newKey.equals(stored.key())) {
            renamed.add(stored.id());
        }
        return true;
    }

    private void planNew() {
        List<RecordTarget<D>> added = targets.stream().filter(target -> target.stored() == null)
                .sorted(Comparator.comparing(RecordTarget::leader, adapter.creationOrder())).toList();
        for (RecordTarget<D> target : added) {
            D draft = adapter.created(target.leader(), context);
            if (draft != null) {
                createdDrafts.put(target, draft);
            }
            add(target, Outcome.CREATED, () -> {
                if (draft == null) {
                    throw new IllegalStateException("A stage with a missing answer must not be carried out");
                }
                target.created(adapter.create(draft));
            });
        }
    }

    private Stream<GrocyRecord> recordsOf(RecordTarget<D> target) {
        return Stream.concat(Stream.of(target.leader()), target.followers().stream());
    }

    private void nameTaken(GrocyRecord record) {
        context.report().say(record.ref(), ImportMessageCode.NAME_TAKEN, ImportArgument.text(record.name()));
    }

    /** The change of the record itself and, for all that share it, the note where they came from. */
    private void add(RecordTarget<D> target, Outcome outcome, Runnable save) {
        StoredRecord<D> stored = target.stored();
        boolean ofImport = isOfImport(target);
        recordsOf(target).forEach(this::saySeparated);
        addChange(target.leader(), target, outcome, save);
        Outcome ofFollowers = stored != null && ofImport && context.behaviour() == ImportBehaviour.SKIP
                ? Outcome.SKIPPED : Outcome.UNCHANGED;
        target.followers().forEach(record -> addChange(record, target, ofFollowers));
    }

    private boolean isOfImport(RecordTarget<D> target) {
        StoredRecord<D> stored = target.stored();
        return stored == null || known.isCreatedByImport(stored.id());
    }

    private void addChange(GrocyRecord record, RecordTarget<D> target, Outcome outcome) {
        addChange(record, target, outcome, () -> { });
    }

    private void addChange(GrocyRecord record, RecordTarget<D> target, Outcome outcome, Runnable save) {
        boolean ofImport = isOfImport(target);
        changes.add(PlannedChange.of(adapter.entity(), outcome, () -> {
            save.run();
            note(record, target, ofImport);
        }));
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
