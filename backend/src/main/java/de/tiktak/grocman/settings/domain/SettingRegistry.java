package de.tiktak.grocman.settings.domain;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** All setting definitions of all modules (the beans of type {@link SettingDefinition}), by key (FM-SET). */
@Component
public class SettingRegistry {

    private final Map<String, SettingDefinition<?>> byKey = new LinkedHashMap<>();

    /** @throws IllegalStateException when two definitions share a key */
    public SettingRegistry(Collection<SettingDefinition<?>> definitions) {
        definitions.stream().sorted(Comparator.comparing(SettingDefinition::key)).forEach(definition -> {
            if (byKey.putIfAbsent(definition.key(), definition) != null) {
                throw new IllegalStateException("Setting " + definition.key() + " is defined twice");
            }
        });
    }

    public Optional<SettingDefinition<?>> find(String key) {
        return Optional.ofNullable(byKey.get(key));
    }

    /** The definitions of one scope, ordered by key. */
    public List<SettingDefinition<?>> ofScope(SettingScope scope) {
        return byKey.values().stream().filter(definition -> definition.scope() == scope).toList();
    }
}
