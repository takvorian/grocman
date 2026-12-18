package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.util.Objects;

/**
 * One text of one key in one language (Q-I18N-1). A missing row means "missing" (W25.2): the clients get the English
 * text instead.
 *
 * <p>{@code defaultContent} is the shipped default of this key and language as of the last start-up sync ({@code null}
 * when none is shipped, e.g. for a language added in W25.3). It is stored so that "reset" needs no files and so that
 * the sync can tell an unmodified text, which follows the shipped default, from one the user changed. {@code modified}
 * is true exactly when the content differs from the shipped default (or there is none).
 */
@Entity
public class UiText extends BaseEntity {

    /** Longest key (column {@code ui_text.text_key}). */
    public static final int KEY_MAX_LENGTH = 150;
    /** Longest text, in UTF-16 characters (columns {@code content}, {@code default_content}): long help texts. */
    public static final int CONTENT_MAX_LENGTH = 4000;

    @Column(nullable = false, length = KEY_MAX_LENGTH)
    private String textKey;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "language_id", nullable = false)
    private Language language;

    @Column(nullable = false, length = CONTENT_MAX_LENGTH)
    private String content;

    @Column(length = CONTENT_MAX_LENGTH)
    private String defaultContent;

    @Column(nullable = false)
    private boolean modified;

    protected UiText() {
    }

    private UiText(String textKey, Language language, String content, String defaultContent) {
        this.textKey = textKey;
        this.language = language;
        this.content = content;
        this.defaultContent = defaultContent;
        this.modified = !content.equals(defaultContent);
    }

    /** A text with its shipped default (start-up sync). */
    public static UiText shipped(String textKey, Language language, String defaultContent) {
        return new UiText(textKey, language, defaultContent, defaultContent);
    }

    /** A text entered by the user where none existed (W25.1, import). */
    public static UiText entered(String textKey, Language language, String content) {
        return new UiText(textKey, language, content, null);
    }

    /** Outcome of {@link #followShippedDefault}. */
    public enum SyncOutcome {
        UNCHANGED,
        UPDATED,
        /** Unmodified text whose default is no longer shipped: delete the row. */
        OBSOLETE
    }

    /**
     * Start-up sync (Q-I18N-2): an unmodified text takes the new shipped default; a modified text keeps its content and
     * only remembers the new default (and counts as unmodified again if it equals it).
     *
     * @param shippedDefault the default now shipped for this key and language, {@code null} if none
     */
    public SyncOutcome followShippedDefault(String shippedDefault) {
        if (Objects.equals(defaultContent, shippedDefault) && modified == !content.equals(shippedDefault)) {
            return SyncOutcome.UNCHANGED;
        }
        if (!modified && shippedDefault == null) {
            return SyncOutcome.OBSOLETE;
        }
        if (!modified) {
            content = shippedDefault;
        }
        defaultContent = shippedDefault;
        modified = !content.equals(shippedDefault);
        return SyncOutcome.UPDATED;
    }

    /** Sets the text entered by the user (W25.1, import); equal to the shipped default it counts as unmodified. */
    public void enter(String newContent) {
        content = newContent;
        modified = !newContent.equals(defaultContent);
    }

    /** Whether there is a shipped default to reset to; without one, resetting removes the text (W25.2). */
    public boolean hasDefault() {
        return defaultContent != null;
    }

    /** Back to the shipped default (W25.2); only when {@link #hasDefault()}. */
    public void resetToDefault() {
        if (defaultContent == null) {
            throw new IllegalStateException("No shipped default for " + textKey);
        }
        content = defaultContent;
        modified = false;
    }

    public String getTextKey() {
        return textKey;
    }

    public Language getLanguage() {
        return language;
    }

    public String getContent() {
        return content;
    }

    public String getDefaultContent() {
        return defaultContent;
    }

    public boolean isModified() {
        return modified;
    }
}
