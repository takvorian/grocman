package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.label.persistence.LabelFormatRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.RejectedChanges;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What the database itself enforces for labels (FM conventions), on H2, MariaDB and PostgreSQL. */
@IntegrationTest
class LabelSchemaIT {

    @Autowired
    private LabelFormatRepository formats;

    @Test // FM-QR-5: names of formats are unique by their comparison key
    void formatNames_areUniqueInTheDatabase() {
        String name = "Format " + UUID.randomUUID();
        formats.saveAndFlush(LabelFormat.ofUser(new LabelFormatDraft(name, TestFormats.A4_24, true)));

        RejectedChanges.assertViolates(() -> formats.saveAndFlush(LabelFormat.ofUser(
                new LabelFormatDraft(name.toUpperCase(), TestFormats.A4_24, true))),
                LabelFormatService.NAME_CONSTRAINT);
    }
}
