package de.tiktak.grocman.settings.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.settings.persistence.SettingRepository;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Remembered filters and columns per user and view (FM-SET "je Benutzer: gemerkte Filter und Spalten", Q-UX-2): a
 * small JSON document per view key the client chooses, stored as text in {@code setting} (scope USER, key
 * {@code view.<viewKey>}) and returned as it is. Each user sees only their own. Bounded: key pattern
 * {@value #VIEW_KEY_PATTERN}, at most {@value #MAX_CONTENT_LENGTH} characters, at most {@value #MAX_VIEWS} views per user
 * (two parallel first saves may exceed the count by one).
 */
@Service
public class ViewStateService {

    public static final String VIEW_KEY_PATTERN = "[a-z][a-zA-Z0-9._-]{0,63}";
    public static final int MAX_CONTENT_LENGTH = Setting.VALUE_MAX_LENGTH;
    public static final int MAX_VIEWS = 100;
    static final String VIEW_KEY_FIELD = "viewKey";
    static final String CONTENT_FIELD = "content";
    private static final Pattern VIEW_KEY = Pattern.compile(VIEW_KEY_PATTERN);

    private final SettingRepository repository;
    private final CurrentUser currentUser;

    public ViewStateService(SettingRepository repository, CurrentUser currentUser) {
        this.repository = repository;
        this.currentUser = currentUser;
    }

    /** @throws NotFoundException 404 when the user has stored nothing for this view */
    @Transactional(readOnly = true)
    public ViewState get(String viewKey) {
        return toState(viewKey, existing(viewKey));
    }

    /**
     * Stores the state of a view, replacing what was there.
     *
     * @param content compact JSON object
     * @param version the version the client read; {@code null} when it has stored nothing yet
     * @throws ConflictException 409 when the version does not match
     * @throws BusinessRuleException 422 {@code VIEW_STATE_LIMIT_REACHED} for a new view beyond {@value #MAX_VIEWS}
     */
    @Transactional
    public ViewState put(String viewKey, String content, @Nullable Long version) {
        long userId = currentUser.require().id();
        String key = settingKey(viewKey);
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new ValidationException(new FieldViolation(CONTENT_FIELD, ErrorCodes.FIELD_VIEW_STATE_TOO_LARGE,
                    MAX_CONTENT_LENGTH));
        }
        Setting row = repository.findByOwnerIdAndSettingKey(userId, key).orElse(null);
        SettingRows.verifyVersion(row, version);
        if (row == null) {
            requireRoomForAnotherView(userId);
            row = repository.save(Setting.ofUser(key, userId, content));
        } else {
            row.changeValue(content);
        }
        SettingRows.flush(repository);
        return toState(viewKey, row);
    }

    /** @throws ConflictException 409 when the version does not match; 404 when nothing is stored */
    @Transactional
    public void delete(String viewKey, long version) {
        Setting row = existing(viewKey);
        SettingRows.verifyVersion(row, version);
        repository.delete(row);
        SettingRows.flush(repository);
    }

    private Setting existing(String viewKey) {
        return repository.findByOwnerIdAndSettingKey(currentUser.require().id(), settingKey(viewKey))
                .orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    private void requireRoomForAnotherView(long userId) {
        if (repository.countByOwnerIdAndSettingKeyStartingWith(userId, SettingsService.VIEW_PREFIX) >= MAX_VIEWS) {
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
        return new ViewState(viewKey, row.getSettingValue(), row.getVersion());
    }
}
