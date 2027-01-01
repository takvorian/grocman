package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** The answer to a question an import used (W26.3): it counts again whenever the same is asked again. */
@Entity
public class ImportAnswer extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ImportSource source;

    /** {@link ImportQuestion#key()}. */
    @Column(nullable = false, updatable = false)
    private String questionKey;

    /** {@link ImportQuestion#subject()}: the key names only the number of the record. */
    @Column(nullable = false)
    private String subject;

    @Column(nullable = false)
    private String answer;

    protected ImportAnswer() {
    }

    ImportAnswer(ImportSource source, String questionKey, GivenAnswer given) {
        this.source = source;
        this.questionKey = questionKey;
        this.subject = given.subject();
        this.answer = given.answer();
    }

    String getQuestionKey() {
        return questionKey;
    }

    GivenAnswer given() {
        return new GivenAnswer(subject, answer);
    }

    void replace(GivenAnswer given) {
        subject = given.subject();
        answer = given.answer();
    }
}
