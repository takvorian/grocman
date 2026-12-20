package de.tiktak.grocman.settings.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.validation.StorableTextValidator;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.settings.persistence.SettingRepository;
import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * Remembered filters and columns per user and view (FM-SET "je Benutzer: gemerkte Filter und Spalten", Q-UX-2): a
 * small JSON object per view key the client chooses, stored as compact text in {@code setting} (scope USER, key
 * {@code view.<viewKey>}). The client gets back the same JSON value (numbers exact, keys in the same order), not
 * necessarily the same text (white space, escapes). Each user sees only their own.
 *
 * <p>Bounded against abuse: key pattern {@value #VIEW_KEY_PATTERN}, at most {@value #MAX_CONTENT_LENGTH} characters,
 * at most {@value #MAX_VIEWS} stored views and {@value #MAX_VIEW_KEYS} view keys ever used per user. The counts are
 * soft limits: parallel first saves of different views may exceed them by the number of parallel requests.
 *
 * <p>Versions are never reused (API-C-6, Q-NF-2): forgetting a view keeps its row without content, and storing the
 * view again continues its version. A client still holding the version of before the delete therefore gets 409, also
 * when someone has stored the view again since.
 */
@Service
public class ViewStateService {

    public static final String VIEW_KEY_PATTERN = "[a-z][a-zA-Z0-9._-]{0,63}";
    public static final int MAX_CONTENT_LENGTH = Setting.VALUE_MAX_LENGTH;
    public static final int MAX_VIEWS = 100;
    /** Stored and forgotten views together; forgotten ones keep their row so that versions are never reused. */
    public static final int MAX_VIEW_KEYS = 2 * MAX_VIEWS;
    static final String VIEW_KEY_FIELD = "viewKey";
    static final String CONTENT_FIELD = "content";
    private static final Pattern VIEW_KEY = Pattern.compile(VIEW_KEY_PATTERN);

    private final SettingRepository repository;
    private final CurrentUser currentUser;

    public ViewStateService(SettingRepository repository, CurrentUser currentUser) {
        this.repository = repository;
        this.currentUser = currentUser;
    }

    /**
     * The stored state of a view; without content and version when the user has stored nothing for it or forgot it
     * (a normal state, not an error). The next {@link #put} then sends no version: a forgotten view's row keeps
     * counting its version, but a client never sees it, so an old version never matches again.
     */
    @Transactional(readOnly = true)
    public ViewState get(String viewKey) {
        return repository.findByOwnerIdAndSettingKey(currentUser.require().id(), settingKey(viewKey))
                .filter(row -> row.getSettingValue() != null)
                .map(row -> toState(viewKey, row))
                .orElseGet(() -> ViewState.notStored(viewKey));
    }

    /**
     * Stores the state of a view, replacing what was there.
     *
     * @param content a JSON object; every string and property name must be storable text
     * @throws ValidationException 400 on {@code content}: {@code VIEW_STATE_NOT_OBJECT}, {@code TEXT_NOT_STORABLE},
     *     {@code VIEW_STATE_TOO_LARGE}
     * @param version the version the client read; {@code null} when nothing is stored (never stored or forgotten)
     * @throws ConflictException 409 when the version does not match
     * @throws BusinessRuleException 422 {@code VIEW_STATE_LIMIT_REACHED} for a new view beyond the limits
     */
    @Transactional
    public ViewState put(String viewKey, JsonNode json, @Nullable Long version) {
        long userId = currentUser.require().id();
        String key = settingKey(viewKey);
        String content = storableContent(json);
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new ValidationException(new FieldViolation(CONTENT_FIELD, ErrorCodes.FIELD_VIEW_STATE_TOO_LARGE,
                    MAX_CONTENT_LENGTH));
        }
        Setting row = repository.findByOwnerIdAndSettingKey(userId, key).orElse(null);
        boolean live = row != null && row.getSettingValue() != null;
        if (live ? !row.getVersion().equals(version) : version != null) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
        if (!live) {
            requireRoomForAnotherView(userId, row == null);
        }
        if (row == null) {
            row = repository.save(Setting.ofUser(key, userId, content));
        } else {
            row.changeValue(content);
        }
        SettingRows.flush(repository);
        return toState(viewKey, row);
    }

    /** The compact JSON text of a view state: an object whose strings and property names are all storable text. */
    private static String storableContent(JsonNode json) {
        if (!json.isObject()) {
            throw new ValidationException(new FieldViolation(CONTENT_FIELD, ErrorCodes.FIELD_VIEW_STATE_NOT_OBJECT));
        }
        if (!isStorable(json)) {
            throw new ValidationException(new FieldViolation(CONTENT_FIELD, ErrorCodes.FIELD_TEXT_NOT_STORABLE));
        }
        return json.toString();
    }

    /** Every string and property name is storable text: no NUL, no unpaired surrogate (else the row is unreadable). */
    private static boolean isStorable(JsonNode node) {
        if (node.isString()) {
            return StorableTextValidator.isStorable(node.stringValue());
        }
        if (node.isObject()) {
            return node.properties().stream().allMatch(property -> StorableTextValidator.isStorable(property.getKey())
                    && isStorable(property.getValue()));
        }
        return node.values().stream().allMatch(ViewStateService::isStorable);
    }

    /**
     * Forgets the state of a view; its row stays without content so that the version keeps counting.
     *
     * @throws ConflictException 409 when the version does not match; 404 when nothing is stored
     */
    @Transactional
    public void delete(String viewKey, long version) {
        Setting row = existing(viewKey);
        SettingRows.verifyVersion(row, version);
        row.changeValue(null);
        SettingRows.flush(repository);
    }

    private Setting existing(String viewKey) {
        return repository.findByOwnerIdAndSettingKey(currentUser.require().id(), settingKey(viewKey))
                .filter(row -> row.getSettingValue() != null)
                .orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    private void requireRoomForAnotherView(long userId, boolean newKey) {
        boolean full = repository.countByOwnerIdAndSettingKeyStartingWithAndSettingValueIsNotNull(userId,
                SettingsService.VIEW_PREFIX) >= MAX_VIEWS
                || newKey && repository.countByOwnerIdAndSettingKeyStartingWith(userId, SettingsService.VIEW_PREFIX)
                        >= MAX_VIEW_KEYS;
        if (full) {
            throw new BusinessRuleException(ErrorCodes.VIEW_STATE_LIMIT_REACHED, MAX_VIEWS);
        }
    }

    private static String settingKey(String viewKey) {
        if (!VIEW_KEY.matcher(viewKey).matches()) {
            throw new ValidationException(new FieldViolation(VIEW_KEY_FIELD, ErrorCodes.FIELD_VIEW_KEY_INVALID,
                    VIEW_KEY_PATTERN));
        }
        return SettingsService.VIEW_PREFIX + viewKey;
    }

    private static ViewState toState(String viewKey, Setting row) {
        return new ViewState(viewKey, Objects.requireNonNull(row.getSettingValue()), row.getVersion());
    }
}
