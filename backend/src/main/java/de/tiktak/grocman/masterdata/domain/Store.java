package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.validation.Colors;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * A store (FM-L-2, FM-L-4, W10.1): name, description, logo, colour (the background when there is no logo), the text
 * that identifies it on receipts, position and active flag.
 */
@Entity
public class Store extends OrderedRecord {

    /** Longest receipt text (column {@code receipt_text}). */
    public static final int RECEIPT_TEXT_MAX_LENGTH = 100;
    /** Tab, line feed, vertical tab, form feed, carriage return, line and paragraph separator. */
    private static final Pattern LINE_BREAK = Pattern.compile("[\\t\\n\\x{0B}\\f\\r\\x{2028}\\x{2029}]");
    /** Runs of spaces (every Unicode space separator). */
    private static final Pattern SPACES = Pattern.compile("\\p{Zs}+");

    /** A file of the file module (foreign key to {@code stored_file}); a PNG of at most 256 px edge length. */
    @Column
    private @Nullable Long logoFileId;

    @Column(nullable = false, length = Colors.LENGTH)
    private String color;

    @Column(length = RECEIPT_TEXT_MAX_LENGTH)
    private @Nullable String receiptText;

    protected Store() {
    }

    /** A new store without logo at position {@code sortOrder}. */
    public Store(StoreDraft draft, int sortOrder) {
        super(draft.name(), draft.description(), draft.active(), sortOrder);
        this.color = Colors.normalize(draft.color());
        this.receiptText = singleLine(draft.receiptText());
    }

    /** Replaces everything the user edits in the form (W10.1); the logo has its own endpoint. */
    public void apply(StoreDraft draft) {
        rename(draft.name());
        describe(draft.description());
        color = Colors.normalize(draft.color());
        receiptText = singleLine(draft.receiptText());
        setActive(draft.active());
    }

    /** FM-L-4: whether {@code text} has no line break or tab inside (a receipt text is one line). */
    public static boolean isSingleLine(String text) {
        return !LINE_BREAK.matcher(text).find();
    }

    /** The receipt text as stored: trimmed, inner spaces collapsed to one, blank as none. */
    private static @Nullable String singleLine(@Nullable String text) {
        String trimmed = optionalText(text);
        return trimmed == null ? null : SPACES.matcher(trimmed).replaceAll(" ");
    }

    public @Nullable Long getLogoFileId() {
        return logoFileId;
    }

    public void setLogoFileId(@Nullable Long logoFileId) {
        this.logoFileId = logoFileId;
    }

    public String getColor() {
        return color;
    }

    /** FM-L-4: the text that identifies the store in a receipt's header; without it the name counts. */
    public @Nullable String getReceiptText() {
        return receiptText;
    }
}
