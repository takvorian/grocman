package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.LanguageCode;
import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Text maintenance (W25.1, W25.2, Q-I18N-5).
 *
 * <p>The table is filtered and paged in the application, not in the database: there are a few thousand texts, and
 * only this way the search behaves the same on H2, MariaDB and PostgreSQL. The search ignores case (Unicode lower case,
 * independent of locale and collation) but not accents: "KÜHL" finds "kühlen", "kuhl" does not.
 */
@Service
public class TextMaintenanceService {

    /** The only sort property of the table. */
    public static final String KEY_PROPERTY = "key";
    /** Request fields named in field errors. */
    public static final String TEXTS_FIELD = "texts";
    public static final String LANGUAGE_FIELD = "language";
    public static final String SCOPE_FIELD = "scope";
    private static final String KEY = ".key";
    private static final String LANGUAGE = ".language";
    private static final String TEXT = ".text";


    private final LanguageRepository languages;
    private final UiTextRepository texts;
    private final ApplicationEventPublisher events;

    TextMaintenanceService(LanguageRepository languages, UiTextRepository texts, ApplicationEventPublisher events) {
        this.languages = languages;
        this.texts = texts;
        this.events = events;
    }

    /**
     * One page of keys with their texts in the shown languages (English first, then by code), sorted by key.
     *
     * @throws ValidationException 400: {@code scope} not one of web, android, server, common ({@code INVALID}); a shown
     *     language that does not exist ({@code LANGUAGE_UNKNOWN} on {@code language})
     */
    @Transactional(readOnly = true)
    public Page<TextKeyEntries> list(TextFilter filter, Pageable pageable) {
        Optional<KeyScope> scope = parseScope(filter.scope());
        List<String> shown = shownLanguages(filter.languages());
        TextTable table = new TextTable(texts.findAllWithLanguage());
        Predicate<String> matches = key -> scope.map(s -> key.startsWith(s.prefix())).orElse(true)
                && (filter.area() == null || filter.area().equals(KeyScope.areaOf(key)));
        String search = filter.search() == null ? "" : lower(filter.search().strip());
        List<TextKeyEntries> rows = table.keys().stream().filter(matches)
                .sorted(keyOrder(pageable.getSort()))
                .map(key -> entries(key, shown, table))
                .filter(row -> search.isEmpty() || containsSearch(row, search))
                .filter(row -> !filter.onlyMissing() || has(row, TextStatus.MISSING))
                .filter(row -> !filter.onlyModified() || has(row, TextStatus.MODIFIED))
                .toList();
        int from = (int) Math.min(pageable.getOffset(), rows.size());
        int to = Math.min(from + pageable.getPageSize(), rows.size());
        return new PageImpl<>(rows.subList(from, to), pageable, rows.size());
    }

    /**
     * The areas of the text keys (W25.1 filter, M1-B0 (8)) with the number of keys in each, by scope and area: the
     * keys of the table, i.e. those with an English text.
     */
    @Transactional(readOnly = true)
    public List<TextArea> areas() {
        Map<KeyScope, Map<String, Long>> counts = new TreeMap<>();
        for (String key : new TextTable(texts.findAllWithLanguage()).keys()) {
            scopeOf(key).ifPresent(scope -> counts.computeIfAbsent(scope, unused -> new TreeMap<>())
                    .merge(KeyScope.areaOf(key), 1L, Long::sum));
        }
        return counts.entrySet().stream().flatMap(scope -> scope.getValue().entrySet().stream()
                .map(area -> new TextArea(scope.getKey(), area.getKey(), area.getValue()))).toList();
    }

    private static Optional<KeyScope> scopeOf(String key) {
        int end = key.indexOf('.');
        return end < 0 ? Optional.empty() : KeyScope.fromParameter(key.substring(0, end));
    }

    private static Optional<KeyScope> parseScope(String scope) {
        if (scope == null) {
            return Optional.empty();
        }
        return Optional.of(KeyScope.fromParameter(scope).orElseThrow(
                () -> new ValidationException(new FieldViolation(SCOPE_FIELD, ErrorCodes.FIELD_INVALID))));
    }

    private List<String> shownLanguages(List<String> requested) {
        Set<String> existing = languages.findAll().stream().map(Language::getCode).collect(Collectors.toSet());
        List<String> shown = requested.isEmpty() ? List.copyOf(existing)
                : requested.stream().map(LanguageCode::canonicalOrUnchanged).distinct().toList();
        if (!existing.containsAll(shown)) {
            throw new ValidationException(new FieldViolation(LANGUAGE_FIELD, ErrorCodes.FIELD_LANGUAGE_UNKNOWN));
        }
        return shown.stream().sorted(Comparator.comparing((String code) -> !LanguageCode.FALLBACK.equals(code))
                .thenComparing(Function.identity())).toList();
    }

    private static Comparator<String> keyOrder(Sort sort) {
        Sort.Order order = sort.getOrderFor(KEY_PROPERTY);
        Comparator<String> ascending = Comparator.naturalOrder();
        return order != null && order.isDescending() ? ascending.reversed() : ascending;
    }

    private static TextKeyEntries entries(String key, List<String> shown, TextTable table) {
        return new TextKeyEntries(key, shown.stream()
                .map(code -> table.find(key, code).map(TextEntry::of).orElseGet(() -> TextEntry.missing(key, code)))
                .toList());
    }

    private static boolean containsSearch(TextKeyEntries row, String search) {
        return lower(row.key()).contains(search) || row.texts().stream()
                .anyMatch(entry -> entry.text() != null && lower(entry.text()).contains(search));
    }

    private static boolean has(TextKeyEntries row, TextStatus status) {
        return row.texts().stream().anyMatch(entry -> entry.status() == status);
    }

    private static String lower(String text) {
        return text.toLowerCase(Locale.ROOT);
    }

    /**
     * Saves several texts, all or nothing (W25.1). Creating a missing text sends no version; changing one sends the
     * version read. A text equal to the shipped default counts as unmodified.
     *
     * @throws ValidationException 400 with a field error per offending entry ({@code texts[i].…}): unknown language or
     *     key, the same key and language twice, and the rules of {@link TextRules} (storable, length, braces,
     *     placeholders of the English text)
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when a version is outdated, or a text was created
     *     (no version sent for a text that exists: the client saw it missing) or removed in the meantime, also when two
     *     users create the same missing text at once ({@link TextWrites})
     */
    @Transactional
    public List<TextEntry> save(List<TextChange> changes) {
        Map<String, Language> byCode = languagesByCode();
        TextTable table = new TextTable(texts.findByKeysWithLanguage(changes.stream().map(TextChange::key)
                .collect(Collectors.toSet())));
        List<FieldViolation> violations = new ArrayList<>();
        Set<List<String>> seen = new HashSet<>();
        for (int i = 0; i < changes.size(); i++) {
            TextChange change = changes.get(i);
            String field = TEXTS_FIELD + "[" + i + "]";
            checkIdentity(field, change.key(), change.language(), byCode, table, seen).ifPresentOrElse(violations::add,
                    () -> checkText(field, change, table).ifPresent(violations::add));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        List<UiText> saved = changes.stream().map(change -> apply(change, byCode, table)).toList();
        TextWrites.saveAllAndFlush(texts, saved);
        events.publishEvent(new TextsChanged());
        return saved.stream().map(TextEntry::of).toList();
    }

    private Optional<FieldViolation> checkIdentity(String field, String key, String language,
            Map<String, Language> byCode, TextTable table, Set<List<String>> seen) {
        if (!byCode.containsKey(language)) {
            return Optional.of(new FieldViolation(field + LANGUAGE, ErrorCodes.FIELD_LANGUAGE_UNKNOWN));
        }
        if (table.english(key).isEmpty()) {
            return Optional.of(new FieldViolation(field + KEY, ErrorCodes.FIELD_TEXT_KEY_UNKNOWN));
        }
        if (!seen.add(List.of(key, language))) {
            return Optional.of(new FieldViolation(field, ErrorCodes.FIELD_TEXT_DUPLICATE));
        }
        return Optional.empty();
    }

    private static Optional<FieldViolation> checkText(String field, TextChange change, TextTable table) {
        return TextRules.violation(field + TEXT, change.text(),
                TextRules.englishPlaceholders(table.english(change.key()).orElseThrow()));
    }

    private static UiText apply(TextChange change, Map<String, Language> byCode, TextTable table) {
        Optional<UiText> existing = table.find(change.key(), change.language());
        if (existing.isEmpty()) {
            requireAbsentVersion(change.version());
            return UiText.entered(change.key(), byCode.get(change.language()), change.text());
        }
        if (change.version() == null) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
        OptimisticLocking.verify(change.version(), existing.get());
        existing.get().enter(change.text());
        return existing.get();
    }

    /** A version for a missing text: someone removed it since it was read. */
    private static void requireAbsentVersion(Long version) {
        if (version != null) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
    }

    /**
     * Resets texts to their shipped default (W25.2); a text without one is removed (status "missing").
     *
     * @throws ValidationException 400 for unknown languages or keys and duplicates ({@code texts[i].…}); a missing
     *     version is refused by the request already (400 {@code NOT_NULL} on {@code texts[i].version})
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when a version is outdated or the text no longer
     *     exists
     */
    @Transactional
    public List<TextEntry> reset(List<TextReset> resets) {
        Map<String, Language> byCode = languagesByCode();
        TextTable table = new TextTable(texts.findByKeysWithLanguage(resets.stream().map(TextReset::key)
                .collect(Collectors.toSet())));
        List<FieldViolation> violations = new ArrayList<>();
        Set<List<String>> seen = new HashSet<>();
        for (int i = 0; i < resets.size(); i++) {
            TextReset reset = resets.get(i);
            checkIdentity(TEXTS_FIELD + "[" + i + "]", reset.key(), reset.language(), byCode, table, seen)
                    .ifPresent(violations::add);
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        List<TextEntry> result = new ArrayList<>();
        for (TextReset reset : resets) {
            UiText text = table.find(reset.key(), reset.language())
                    .orElseThrow(() -> new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION));
            OptimisticLocking.verify(reset.version(), text);
            if (text.hasDefault()) {
                text.resetToDefault();
                result.add(TextEntry.of(texts.saveAndFlush(text)));
            } else {
                texts.delete(text);
                result.add(TextEntry.missing(reset.key(), reset.language()));
            }
        }
        texts.flush();
        events.publishEvent(new TextsChanged());
        return result;
    }

    private Map<String, Language> languagesByCode() {
        return languages.findAll().stream().collect(Collectors.toMap(Language::getCode, Function.identity()));
    }
}
