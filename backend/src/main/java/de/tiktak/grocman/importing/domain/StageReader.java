package de.tiktak.grocman.importing.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Reads the source for a stage and notices when it was changed meanwhile: nothing is frozen while it is read. */
@Component
class StageReader {

    ImportStage.StageData read(ImportStage stage, GrocyClient grocy, StageReport report, StageHandover handover) {
        Optional<String> before = grocy.changedTime();
        ImportStage.StageData data = stage.read(grocy, report, handover);
        if (!grocy.changedTime().equals(before)) {
            report.say(ImportMessageCode.GROCY_CHANGED_WHILE_READING);
        }
        return data;
    }

    /** What is said once per run or preview about the version. */
    static List<ImportNotice> versionHints(GrocyVersion version) {
        return version.isNewerThanTested() ? List.of(ImportNotice.of(ImportMessageCode.GROCY_VERSION_NEWER,
                ImportArgument.text(version.toString()),
                ImportArgument.text(GrocyVersion.NEWEST_TESTED.toString()))) : List.of();
    }
}
