package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** The answer to a question an import used (W26.3): it counts again whenever the question is asked again. */
@Entity
public class ImportAnswer extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ImportSource source;

    /** {@link ImportQuestion#key()}. */
    @Column(nullable = false, updatable = false)
    private String questionKey;

    @Column(nullable = false)
    private String answer;

    protected ImportAnswer() {
    }

    ImportAnswer(ImportSource source, String questionKey, String answer) {
        this.source = source;
        this.questionKey = questionKey;
        this.answer = answer;
    }

    String getQuestionKey() {
        return questionKey;
    }

    String getAnswer() {
        return answer;
    }

    void setAnswer(String answer) {
        this.answer = answer;
    }
}
