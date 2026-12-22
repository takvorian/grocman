package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.validation.Colors;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.jspecify.annotations.Nullable;

/**
 * A store (FM-L-2, FM-L-4, W10.1): name, description, logo, colour (the background when there is no logo), the text
 * that identifies it on receipts, position and active flag.
 */
@Entity
public class Store extends OrderedRecord {

    /** Longest receipt text (column {@code receipt_text}). */
    public static final int RECEIPT_TEXT_MAX_LENGTH = 100;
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
        this.receiptText = SingleLineText.stored(draft.receiptText());
    }

    /** Replaces everything the user edits in the form (W10.1); the logo has its own endpoint. */
    public void apply(StoreDraft draft) {
        rename(draft.name());
        describe(draft.description());
        color = Colors.normalize(draft.color());
        receiptText = SingleLineText.stored(draft.receiptText());
        setActive(draft.active());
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
