package de.tiktak.grocman.importing.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A hint of a preview or a message of a run (FM-IMP-5).
 *
 * @param entity with number and name of the record in the source; absent when it is about the whole stage
 * @param code text {@code server.import.message.<code>}
 */
public record ImportNotice(ImportMessageLevel level, @Nullable ImportEntity entity, @Nullable String externalId,
        @Nullable String recordName, String code, List<ImportArgument> arguments) {

    static ImportNotice of(@Nullable SourceRef record, ImportMessageCode code, ImportArgument... arguments) {
        return record == null ? new ImportNotice(code.level(), null, null, null, code.name(), List.of(arguments))
                : new ImportNotice(code.level(), record.entity(), record.externalId(), record.name(), code.name(),
                        List.of(arguments));
    }
}
