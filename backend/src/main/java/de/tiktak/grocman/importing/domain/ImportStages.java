package de.tiktak.grocman.importing.domain;

import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Component;

/** All stages there are, in the order they run in. */
@Component
class ImportStages {

    private final List<ImportStage> stages;

    ImportStages(List<ImportStage> stages) {
        this.stages = List.copyOf(stages);
    }

    List<ImportStage> of(Collection<ImportScope> scopes) {
        return stages.stream().filter(stage -> scopes.contains(stage.scope())).toList();
    }
}
