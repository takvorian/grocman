package de.tiktak.grocman.masterdata.domain;

/**
 * The fixed selection of symbols for actions (FM-ST, W09.1), labelled {@code common.enum.ActionIcon.<VALUE>}. Clients
 * bundle one picture per value; {@link #OTHER} is the neutral symbol for anything else.
 */
public enum ActionIcon {
    COOK,
    BAKE,
    FRY,
    GRILL,
    STEAM,
    BLANCH,
    FREEZE,
    THAW,
    SOAK,
    CUT,
    PEEL,
    GRATE,
    MIX,
    PORTION,
    MARINATE,
    PICKLE,
    FERMENT,
    DRY,
    OPEN,
    OTHER
}
