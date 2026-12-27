package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NameCandidates;
import java.util.List;

/** 422 {@code NAME_NOT_RESOLVED}: each name in question in {@code errors}, with what it may have meant. */
class NamesNotResolvedException extends BusinessRuleException {

    private static final long serialVersionUID = 1L;

    private final transient List<FieldViolation> fieldViolations;
    private final transient List<NameCandidates> candidates;

    NamesNotResolvedException(List<FieldViolation> fieldViolations, List<NameCandidates> candidates) {
        super(ErrorCodes.NAME_NOT_RESOLVED);
        this.fieldViolations = List.copyOf(fieldViolations);
        this.candidates = List.copyOf(candidates);
    }

    @Override
    public List<FieldViolation> getFieldViolations() {
        return fieldViolations;
    }

    @Override
    public List<NameCandidates> getCandidates() {
        return candidates;
    }
}
