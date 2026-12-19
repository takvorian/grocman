package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.json.ExternalJson;
import de.tiktak.grocman.common.text.LanguageCode;
import de.tiktak.grocman.common.text.PropertiesFormat;
import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.TreeMap;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;

/**
 * Export and import of the texts of one language (W25.4), for translating outside the application.
 *
 * <p>Export: every key with the current text of the language; a missing text is written empty. Import: all or
 * nothing, at most {@value #MAX_IMPORT_BYTES} bytes of UTF-8; empty texts are skipped (so an exported file can be
 * filled in and imported again), unknown keys are ignored and counted, every other text is checked like in
 * {@link TextMaintenanceService#save} and saved; a text that differs from the shipped default counts as modified.
 * Field errors name the key. An import does not check versions: it is a deliberate overwrite. The file is read and
 * parsed ({@link #read}) before the importing transaction starts, so a slow upload holds no connection.
 */
@Service
public class TextTransferService {

    /** Largest importable file: about ten times the size of all texts of a language. */
    public static final int MAX_IMPORT_BYTES = 2 * 1024 * 1024;
    /** Field of the file content in field errors. */
    public static final String CONTENT_FIELD = "content";

    private final LanguageRepository languages;
    private final UiTextRepository texts;
    private final ExternalJson externalJson;
    private final ApplicationEventPublisher events;

    TextTransferService(LanguageRepository languages, UiTextRepository texts, ExternalJson externalJson,
            ApplicationEventPublisher events) {
        this.languages = languages;
        this.texts = texts;
        this.externalJson = externalJson;
        this.events = events;
    }

    /** An exported file: the canonical code of its language and its content. */
    public record Export(String language, String content) {
    }

    /**
     * Every key with its text in {@code code} ({@code ""} when missing), sorted by key, as file content.
     *
     * @throws NotFoundException 404 {@code LANGUAGE_NOT_FOUND}
     */
    @Transactional(readOnly = true)
    public Export export(String code, TransferFormat format) {
        Language language = find(code);
        Map<String, String> entries = new TreeMap<>();
        texts.findKeysOf(LanguageCode.FALLBACK).forEach(key -> entries.put(key, ""));
        texts.findByLanguageWithLanguage(language).forEach(text -> entries.put(text.getTextKey(), text.getContent()));
        return new Export(language.getCode(), switch (format) {
            case PROPERTIES -> PropertiesFormat.write(entries);
            case JSON -> externalJson.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(entries);
        });
    }

    /**
     * Reads and parses an uploaded file, without a transaction (call it before {@link #importTexts}).
     *
     * @throws ImportTooLargeException 413 above {@value #MAX_IMPORT_BYTES} bytes
     * @throws ValidationException 400: {@code IMPORT_UNREADABLE} on {@code content} for invalid UTF-8, properties or
     *     JSON (not one object of strings); {@code TEXT_DUPLICATE} on the key for a key that occurs twice
     */
    public SequencedMap<String, String> read(TransferFormat format, InputStream content) {
        return parse(format, readLimited(content));
    }

    /**
     * Imports the entries of a file ({@link #read}) into language {@code code}, with the checks of
     * {@link TextMaintenanceService#save} ({@link TextRules}).
     *
     * @throws NotFoundException 404 {@code LANGUAGE_NOT_FOUND}
     * @throws ValidationException 400: {@link TextRules} violations on the key
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION} when another user
     *     created one of the texts meanwhile
     */
    @Transactional
    public ImportResult importTexts(String code, Map<String, String> entries) {
        Language language = find(code);
        TextTable english = new TextTable(texts.findByLanguageWithLanguage(find(LanguageCode.FALLBACK)));
        TextTable current = new TextTable(texts.findByLanguageWithLanguage(language));
        List<FieldViolation> violations = new ArrayList<>();
        Map<String, String> accepted = new LinkedHashMap<>();
        int unknown = 0;
        int skipped = 0;
        int unchanged = 0;
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            String key = entry.getKey();
            String text = entry.getValue();
            if (english.english(key).isEmpty()) {
                unknown++;
            } else if (text.isEmpty()) {
                skipped++;
            } else if (current.find(key, code(language)).map(UiText::getContent).filter(text::equals).isPresent()) {
                unchanged++;
            } else {
                TextRules.violation(key, text, TextRules.englishPlaceholders(english.english(key).orElseThrow()))
                        .ifPresentOrElse(violations::add, () -> accepted.put(key, text));
            }
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        List<UiText> saved = new ArrayList<>();
        accepted.forEach((key, text) -> saved.add(current.find(key, code(language)).map(existing -> {
            existing.enter(text);
            return existing;
        }).orElseGet(() -> UiText.entered(key, language, text))));
        TextWrites.saveAllAndFlush(texts, saved);
        events.publishEvent(new TextsChanged());
        return new ImportResult(saved.size(), unchanged, skipped, unknown);
    }

    private static String code(Language language) {
        return language.getCode();
    }

    private static String readLimited(InputStream content) {
        try {
            byte[] bytes = content.readNBytes(MAX_IMPORT_BYTES + 1);
            if (bytes.length > MAX_IMPORT_BYTES) {
                throw new ImportTooLargeException();
            }
            return PropertiesFormat.decodeUtf8(bytes);
        } catch (PropertiesFormat.UnreadableException e) {
            throw unreadable();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private SequencedMap<String, String> parse(TransferFormat format, String content) {
        try {
            return switch (format) {
                case PROPERTIES -> PropertiesFormat.parse(content);
                case JSON -> parseJson(content);
            };
        } catch (PropertiesFormat.DuplicateKeyException e) {
            throw new ValidationException(new FieldViolation(e.key(), ErrorCodes.FIELD_TEXT_DUPLICATE));
        } catch (PropertiesFormat.UnreadableException | JacksonException e) {
            throw unreadable();
        }
    }

    /** One object whose values are all strings; a duplicate key is an error, not "last one wins". */
    private SequencedMap<String, String> parseJson(String content) throws PropertiesFormat.UnreadableException {
        JsonNode root = externalJson.mapper().reader().with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .readTree(content);
        if (root == null || !root.isObject()) {
            throw new PropertiesFormat.UnreadableException("Not a JSON object");
        }
        SequencedMap<String, String> entries = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> property : root.properties()) {
            if (!property.getValue().isString()) {
                throw new PropertiesFormat.UnreadableException("Not a string: " + property.getKey());
            }
            entries.put(property.getKey(), property.getValue().asString());
        }
        return entries;
    }

    private static ValidationException unreadable() {
        return new ValidationException(new FieldViolation(CONTENT_FIELD, ErrorCodes.FIELD_IMPORT_UNREADABLE));
    }

    private Language find(String code) {
        return LanguageCode.canonical(code).flatMap(languages::findByCode)
                .orElseThrow(() -> new NotFoundException(ErrorCodes.LANGUAGE_NOT_FOUND));
    }
}
