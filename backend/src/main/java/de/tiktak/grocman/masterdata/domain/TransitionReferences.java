package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/** The records a state transition refers to, found and checked. */
record TransitionReferences(Action action, @Nullable State fromState, State toState,
        @Nullable Location targetLocation) {
}
