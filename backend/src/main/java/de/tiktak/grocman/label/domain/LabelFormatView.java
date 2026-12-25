package de.tiktak.grocman.label.domain;

/**
 * A label format as read (FM-QR-5).
 *
 * @param system shipped with the installation
 */
public record LabelFormatView(long id, long version, String name, LabelSpec spec, boolean system, boolean active) {

    static LabelFormatView of(LabelFormat format) {
        return new LabelFormatView(format.getId(), format.getVersion(), format.getName(), format.getSpec(),
                format.isSystem(), format.isActive());
    }
}
