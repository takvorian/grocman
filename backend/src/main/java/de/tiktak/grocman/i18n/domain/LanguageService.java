package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.LanguageCode;
import de.tiktak.grocman.common.text.ShippedTexts;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Languages (W25.3, Q-I18N-5). Rules: English is always active and cannot be deleted; exactly one language is the
 * default language, which is active and cannot be deleted (another one is made default instead); shipped languages
 * cannot be deleted, because the next start would create them again, but can be deactivated. An inactive language is
 * neither negotiated nor delivered, but its texts can be maintained.
 *
 * <p>Deleting a language deletes its texts. Users who selected it keep the code in their profile; their texts and
 * messages come from the base language or English until they choose another one, and the clients fall back to the
 * default language because the delivery answers 404.
 */
@Service
public class LanguageService {

    /** Request fields named in field errors. */
    public static final String CODE_FIELD = "code";
    public static final String NAME_FIELD = "name";

    private final LanguageRepository languages;
    private final UiTextRepository texts;
    private final ApplicationEventPublisher events;
    private final Set<String> shippedLanguages;

    LanguageService(LanguageRepository languages, UiTextRepository texts, ApplicationEventPublisher events) {
        this.languages = languages;
        this.texts = texts;
        this.events = events;
        this.shippedLanguages = ShippedTexts.fromClasspath().languages();
    }

    /** The active languages (public, sign-in page). */
    @Transactional(readOnly = true)
    public Page<LanguageInfo> listActive(Pageable pageable) {
        return languages.findByActiveTrue(pageable).map(this::info);
    }

    /** All languages, active or not (maintenance). */
    @Transactional(readOnly = true)
    public Page<LanguageInfo> listAll(Pageable pageable) {
        return languages.findAll(pageable).map(this::info);
    }

    /**
     * One language, active or not, code in any case (maintenance).
     *
     * @throws NotFoundException 404 {@code LANGUAGE_NOT_FOUND}
     */
    @Transactional(readOnly = true)
    public LanguageInfo get(String code) {
        return info(find(code));
    }

    /**
     * Adds a language, not default.
     *
     * @throws ValidationException 400: {@code code} not a language with optional region
     *     ({@code LANGUAGE_CODE_INVALID}),
     *     {@code name} breaks {@link UniqueNames#requireValidName} (at most {@value Language#NAME_MAX_LENGTH})
     * @throws ConflictException 409 {@code LANGUAGE_EXISTS}, also when another request added the same code meanwhile
     */
    @Transactional
    public LanguageInfo create(String code, String name, boolean active) {
        String canonical = LanguageCode.canonical(code).orElseThrow(() -> new ValidationException(
                new FieldViolation(CODE_FIELD, ErrorCodes.FIELD_LANGUAGE_CODE_INVALID)));
        UniqueNames.requireValidName(NAME_FIELD, name, Language.NAME_MAX_LENGTH);
        if (languages.existsByCode(canonical)) {
            throw ConflictException.onField(CODE_FIELD, ErrorCodes.FIELD_LANGUAGE_EXISTS);
        }
        Language language = saveNew(new Language(canonical, name, active));
        events.publishEvent(new TextsChanged());
        return info(language);
    }

    /**
     * The checks before rule out every other value the database could reject: a violated constraint is the unique
     * code, taken by a concurrent request since the check.
     */
    private Language saveNew(Language language) {
        try {
            return languages.saveAndFlush(language);
        } catch (DataIntegrityViolationException concurrentCreation) {
            throw ConflictException.onField(CODE_FIELD, ErrorCodes.FIELD_LANGUAGE_EXISTS);
        }
    }

    /**
     * Replaces name, active flag and default flag. Making a language default takes the flag from the previous one.
     *
     * @throws NotFoundException 404 {@code LANGUAGE_NOT_FOUND}
     * @throws ValidationException 400 for an invalid name or a missing version
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}
     * @throws BusinessRuleException 422 {@code LANGUAGE_FALLBACK_REQUIRED} when English is deactivated,
     *     {@code LANGUAGE_DEFAULT_REQUIRED} when the default language is deactivated or loses the default flag, or an
     *     inactive language is made default
     */
    @Transactional
    public LanguageInfo update(String code, long version, String name, boolean active, boolean defaultLanguage) {
        Language language = find(code);
        OptimisticLocking.verify(version, language);
        UniqueNames.requireValidName(NAME_FIELD, name, Language.NAME_MAX_LENGTH);
        if (language.isFallback() && !active) {
            throw new BusinessRuleException(ErrorCodes.LANGUAGE_FALLBACK_REQUIRED);
        }
        if ((language.isDefaultLanguage() || defaultLanguage) && (!active || !defaultLanguage)) {
            throw new BusinessRuleException(ErrorCodes.LANGUAGE_DEFAULT_REQUIRED);
        }
        if (defaultLanguage && !language.isDefaultLanguage()) {
            languages.findAll().stream().filter(Language::isDefaultLanguage)
                    .forEach(previous -> previous.setDefaultLanguage(false));
            language.setDefaultLanguage(true);
        }
        language.setName(name);
        language.setActive(active);
        languages.flush();
        events.publishEvent(new TextsChanged());
        return info(language);
    }

    /**
     * Deletes a language and its texts.
     *
     * @throws NotFoundException 404 {@code LANGUAGE_NOT_FOUND}
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}
     * @throws BusinessRuleException 422 {@code LANGUAGE_FALLBACK_REQUIRED} (English), {@code LANGUAGE_DEFAULT_REQUIRED}
     *     (the default language), {@code LANGUAGE_SHIPPED} (a language with shipped texts)
     */
    @Transactional
    public void delete(String code, long version) {
        Language language = find(code);
        OptimisticLocking.verify(version, language);
        if (language.isFallback()) {
            throw new BusinessRuleException(ErrorCodes.LANGUAGE_FALLBACK_REQUIRED);
        }
        if (language.isDefaultLanguage()) {
            throw new BusinessRuleException(ErrorCodes.LANGUAGE_DEFAULT_REQUIRED);
        }
        if (shippedLanguages.contains(language.getCode())) {
            throw new BusinessRuleException(ErrorCodes.LANGUAGE_SHIPPED);
        }
        texts.deleteByLanguage(language);
        languages.delete(languages.getReferenceById(language.getId()));
        languages.flush();
        events.publishEvent(new TextsChanged());
    }

    /** Progress of every language, English first, then by code (W25.3). */
    @Transactional(readOnly = true)
    public List<LanguageProgress> progress() {
        Map<String, Long> counts = texts.countByLanguage().stream()
                .collect(Collectors.toMap(TextCount::language, TextCount::count));
        long total = counts.getOrDefault(LanguageCode.FALLBACK, 0L);
        return languages.findAll().stream().map(Language::getCode)
                .sorted(Comparator.comparing((String code) -> !LanguageCode.FALLBACK.equals(code))
                        .thenComparing(Comparator.naturalOrder()))
                .map(code -> LanguageProgress.of(code, counts.getOrDefault(code, 0L), total))
                .toList();
    }

    private LanguageInfo info(Language language) {
        return LanguageInfo.of(language, shippedLanguages.contains(language.getCode()));
    }

    private Language find(String code) {
        return LanguageCode.canonical(code).flatMap(languages::findByCode)
                .orElseThrow(() -> new NotFoundException(ErrorCodes.LANGUAGE_NOT_FOUND));
    }
}
