package de.tiktak.grocman.label.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.GrocmanApplication;
import de.tiktak.grocman.label.persistence.LabelFormatRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * Shipped label formats at the first installation and later starts (FM-QR-5, Q-I18N-7), on an H2 database of its own;
 * {@code LabelFormatsFirstStartIT} covers the database-specific part.
 */
class LabelFormatsStartTest {

    @Test // FM-QR-5, Q-I18N-7: created once in the installation language; changes and deletions survive a restart
    void shippedFormats_areCreatedOnce() {
        String database = "jdbc:h2:mem:labels-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        try (ConfigurableApplicationContext context = start(database, "de")) {
            LabelFormatService formats = context.getBean(LabelFormatService.class);
            List<LabelFormatView> shipped = formats.list(null, PageRequest.of(0, 50, Sort.by("id"))).getContent();

            assertThat(shipped).extracting(LabelFormatView::name).containsExactly("A4 · 24 Etiketten · 70 × 37 mm",
                    "A4 · 40 Etiketten · 52,5 × 29,7 mm", "A4 · 65 Etiketten · 38,1 × 21,2 mm",
                    "A4 · 21 Etiketten · 63,5 × 38,1 mm", "A4 Normalpapier zum Ausschneiden");
            assertThat(shipped).allMatch(LabelFormatView::system).allMatch(LabelFormatView::active);
            LabelFormatView first = shipped.getFirst();
            formats.update(first.id(), first.version(), new LabelFormatDraft("Mein Bogen",
                    TestFormats.grid(first.spec(), 3, 7), true));
            formats.delete(shipped.getLast().id(), shipped.getLast().version());
        }

        try (ConfigurableApplicationContext restarted = start(database, "en")) {
            assertThat(restarted.getBean(LabelFormatRepository.class).count()).isEqualTo(4);
            LabelFormatView changed = restarted.getBean(LabelFormatService.class)
                    .list(true, PageRequest.of(0, 1, Sort.by("id"))).getContent().getFirst();
            assertThat(changed.name()).isEqualTo("Mein Bogen");
            assertThat(changed.spec().rows()).isEqualTo(7);
            assertThat(changed.system()).isTrue();
        }
    }

    private static ConfigurableApplicationContext start(String databaseUrl, String language) {
        // Profile test: its changelog adds the tables of the test entities. Command-line arguments override the yaml.
        return new SpringApplicationBuilder(GrocmanApplication.class).profiles("test").run("--server.port=0",
                "--spring.datasource.url=" + databaseUrl,
                "--spring.datasource.username=sa",
                "--spring.datasource.password=",
                "--grocman.admin.password=first-password",
                "--grocman.installation.language=" + language);
    }
}
