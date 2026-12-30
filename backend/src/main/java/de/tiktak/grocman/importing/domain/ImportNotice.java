package de.tiktak.grocman.importing.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A hint of a preview or a message of a run (FM-IMP-5).
 *
 * @param entity with number and name of the record in the source; alone when it is about the whole kind, absent when it
 *     is about the whole stage
 * @param code text {@code server.import.message.<code>}
 * @param questionKey {@link ImportQuestion#key()} when it is about the answer to a question
 */
public record ImportNotice(ImportMessageLevel level, @Nullable ImportEntity entity, @Nullable String externalId,
        @Nullable String recordName, String code, List<ImportArgument> arguments, @Nullable String questionKey) {

    /** About the whole run or stage. */
    static ImportNotice of(ImportMessageCode code, ImportArgument... arguments) {
        return new ImportNotice(code.level(), null, null, null, code.name(), List.of(arguments), null);
    }

    static ImportNotice of(ImportEntity entity, ImportMessageCode code, ImportArgument... arguments) {
        return new ImportNotice(code.level(), entity, null, null, code.name(), List.of(arguments), null);
    }

    static ImportNotice of(SourceRef record, @Nullable String questionKey, ImportMessageCode code,
            ImportArgument... arguments) {
        return new ImportNotice(code.level(), record.entity(), record.externalId(), record.name(), code.name(),
                List.of(arguments), questionKey);
    }
}
