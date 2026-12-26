package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.label.persistence.LabelFormatRepository;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import de.tiktak.grocman.masterdata.domain.SortAliases;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Label formats (FM-QR-5, FM-QR-6, W27.5): unique names, everything fits the sheet and the label. No record refers to a
 * format, so every one can be deleted; a default format that no longer exists counts as none ({@link LabelSettings}).
 */
@Service
public class LabelFormatService {

    static final String NAME_CONSTRAINT = "uk_label_format_normalized_name";
    private static final String NAME_FIELD = "name";
    private static final Map<String, String> SORT_ALIASES = Map.of(NAME_FIELD, "normalizedName");

    private final LabelFormatRepository formats;
    private final LabelFont font;

    LabelFormatService(LabelFormatRepository formats, LabelFont font) {
        this.formats = formats;
        this.font = font;
    }

    /** One page of formats. */
    @Transactional(readOnly = true)
    public Page<LabelFormatView> list(@Nullable Boolean active, Pageable pageable) {
        Pageable sorted = SortAliases.replace(pageable, SORT_ALIASES);
        Page<LabelFormat> page = active == null ? formats.findAll(sorted) : formats.findByActive(active, sorted);
        return page.map(LabelFormatView::of);
    }

    /** @throws NotFoundException 404 when the format does not exist */
    @Transactional(readOnly = true)
    public LabelFormatView get(long id) {
        return LabelFormatView.of(find(id));
    }

    /**
     * Adds a format; a copy is a new format with the values of another one (W27.5).
     *
     * @throws ValidationException 400 for an invalid name or with everything that does not fit
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE}
     */
    @Transactional
    public LabelFormatView create(LabelFormatDraft draft) {
        check(draft, null);
        return save(LabelFormat.ofUser(draft));
    }

    /**
     * Replaces every value of a format, shipped or not.
     *
     * @throws NotFoundException 404 when the format does not exist
     * @throws ValidationException 400 as for {@link #create}
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}, {@code NAME_NOT_UNIQUE}
     */
    @Transactional
    public LabelFormatView update(long id, long version, LabelFormatDraft draft) {
        LabelFormat format = find(id);
        OptimisticLocking.verify(version, format);
        check(draft, id);
        format.change(draft);
        return save(format);
    }

    /**
     * Deletes a format, shipped or not.
     *
     * @throws NotFoundException 404 when the format does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public void delete(long id, long version) {
        LabelFormat format = find(id);
        OptimisticLocking.verify(version, format);
        formats.delete(format);
        formats.flush();
    }

    private void check(LabelFormatDraft draft, @Nullable Long ownId) {
        UniqueNames.requireValidName(NAME_FIELD, draft.name(), NamedRecord.NAME_MAX_LENGTH);
        List<FieldViolation> violations = new LabelGeometry(draft.spec()).violations(font);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        String key = UniqueNames.comparisonKey(draft.name());
        if (ownId == null ? formats.existsByNormalizedName(key)
                : formats.existsByNormalizedNameAndIdNot(key, ownId)) {
            throw nameNotUnique();
        }
    }

    private LabelFormatView save(LabelFormat format) {
        return LabelFormatView.of(UniqueViolations.translate(() -> formats.saveAndFlush(format), NAME_CONSTRAINT,
                LabelFormatService::nameNotUnique));
    }

    private LabelFormat find(long id) {
        return formats.findById(id).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    private static ConflictException nameNotUnique() {
        return ConflictException.onField(NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE);
    }
}
