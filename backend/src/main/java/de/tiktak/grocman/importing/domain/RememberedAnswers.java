package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.importing.persistence.ImportAnswerRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** The answers imports were given (W26.3). Used inside the transaction of a stage or preview. */
@Component
class RememberedAnswers {

    private final ImportAnswerRepository answers;

    RememberedAnswers(ImportAnswerRepository answers) {
        this.answers = answers;
    }

    /** By the key of the question. */
    Map<String, String> of(ImportSource source) {
        return answers.findBySource(source).stream()
                .collect(Collectors.toMap(ImportAnswer::getQuestionKey, ImportAnswer::getAnswer));
    }

    /** Remembers what a stage has used; a new answer replaces the one before. */
    void save(ImportSource source, Map<String, String> used) {
        if (used.isEmpty()) {
            return;
        }
        Map<String, String> added = new HashMap<>(used);
        for (ImportAnswer known : answers.findBySource(source)) {
            String answer = added.remove(known.getQuestionKey());
            if (answer != null) {
                known.setAnswer(answer);
            }
        }
        answers.saveAll(added.entrySet().stream()
                .map(answer -> new ImportAnswer(source, answer.getKey(), answer.getValue())).toList());
    }
}
