package de.tiktak.grocman.label.domain;

/** What a request says about a label format (W27.5). */
public record LabelFormatDraft(String name, LabelSpec spec, boolean active) {
}
