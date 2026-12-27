package de.tiktak.grocman.common.error;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** What a name of a request that names no record, or several, may have meant (API-SCRIPT-2). */
@Schema(name = "NameCandidates", description = "The records a name of the request may have meant.")
public record NameCandidates(
        @Schema(description = "Path of the name, as in errors, e.g. lines[0].productName.") String field,
        @Schema(description = "For an ambiguous name every record with it, else active records with a similar name, "
                + "the closest first, at most 10; empty when there is none.")
        List<NameCandidate> records) {

    /** An active record. */
    @Schema(name = "NameCandidate", description = "An active record a name may have meant.")
    public record NameCandidate(Long id, String name) {
    }
}
