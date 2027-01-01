package de.tiktak.grocman.importing.domain;

/** Weight of a message of the log. */
public enum ImportMessageLevel {

    INFO,
    /** Something was left out or taken over differently. */
    WARNING,
    /** Why a stage failed. */
    ERROR
}
