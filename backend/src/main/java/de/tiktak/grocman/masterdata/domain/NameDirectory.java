package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Finds records by the name a file gives them, and the name by which a file finds a record again (W06.5). Names are
 * compared by their comparison key. A record may have several names, the preferred one first; a preferred name of any
 * record goes before another record's further names. {@code #<id>} always names a record, unless it is a name itself.
 */
final class NameDirectory {

    private static final Pattern BY_ID = Pattern.compile("#(\\d{1,18})");

    /** @param names the preferred one first */
    record Entry(long id, List<String> names) {

        Entry(long id, String name) {
            this(id, List.of(name));
        }
    }

    private final Map<Long, List<String>> names = new HashMap<>();
    /** Per rank of a name (0 = preferred) the records by comparison key. */
    private final List<Map<String, Set<Long>>> ranks = new ArrayList<>();

    NameDirectory(List<Entry> entries) {
        for (Entry entry : entries) {
            names.put(entry.id(), entry.names());
            for (int rank = 0; rank < entry.names().size(); rank++) {
                if (ranks.size() == rank) {
                    ranks.add(new HashMap<>());
                }
                ranks.get(rank).computeIfAbsent(UniqueNames.comparisonKey(entry.names().get(rank)),
                        key -> new LinkedHashSet<>()).add(entry.id());
            }
        }
    }

    /** The directory in which these records have that name instead of their own; those not known yet are added. */
    NameDirectory with(Map<Long, String> changed) {
        List<Entry> entries = new ArrayList<>();
        names.forEach((id, own) -> entries.add(changed.containsKey(id) ? new Entry(id, changed.get(id))
                : new Entry(id, own)));
        changed.forEach((id, name) -> {
            if (!names.containsKey(id)) {
                entries.add(new Entry(id, name));
            }
        });
        return new NameDirectory(entries);
    }

    boolean contains(long id) {
        return names.containsKey(id);
    }

    /** The record with this preferred name, for names that are unique. */
    Optional<Long> findByName(String name) {
        return ranks.isEmpty() ? Optional.empty() : ranks.getFirst().getOrDefault(UniqueNames.comparisonKey(name),
                Set.of()).stream().findFirst();
    }

    /** The records this text names: none, one, or several when the name is ambiguous. */
    Set<Long> find(String text) {
        String key = UniqueNames.comparisonKey(text);
        for (Map<String, Set<Long>> rank : ranks) {
            if (rank.containsKey(key)) {
                return rank.get(key);
            }
        }
        var byId = BY_ID.matcher(UniqueNames.displayName(text));
        return byId.matches() && contains(Long.parseLong(byId.group(1))) ? Set.of(Long.parseLong(byId.group(1)))
                : Set.of();
    }

    /** The first name by which {@link #find} finds this record and no other. */
    String nameOf(long id) {
        return names.getOrDefault(id, List.of()).stream().filter(name -> find(name).equals(Set.of(id))).findFirst()
                .orElse("#" + id);
    }
}
