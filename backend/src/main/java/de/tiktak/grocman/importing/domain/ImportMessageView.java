package de.tiktak.grocman.importing.domain;

/** A message of the log with its number. */
public record ImportMessageView(long id, ImportNotice notice) {
}
