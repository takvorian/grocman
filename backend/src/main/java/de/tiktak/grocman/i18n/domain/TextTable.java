package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.text.LanguageCode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Loaded texts indexed by key and language code. */
final class TextTable {

    private final Map<String, Map<String, UiText>> byKey = new HashMap<>();

    TextTable(List<UiText> texts) {
        texts.forEach(text -> byKey.computeIfAbsent(text.getTextKey(), key -> new HashMap<>())
                .put(text.getLanguage().getCode(), text));
    }

    Optional<UiText> find(String key, String language) {
        return Optional.ofNullable(byKey.getOrDefault(key, Map.of()).get(language));
    }

    /** The English text of a key: it exists exactly for the known keys. */
    Optional<UiText> english(String key) {
        return find(key, LanguageCode.FALLBACK);
    }

    /** The keys with an English text, i.e. all known keys. */
    Set<String> keys() {
        return byKey.entrySet().stream().filter(entry -> entry.getValue().containsKey(LanguageCode.FALLBACK))
                .map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet());
    }
}
