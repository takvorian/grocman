package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.GrocmanApplication;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * Shipped units at the first installation and later starts (FM-U-7, Q-I18N-7). Each case gets an H2 database of its
 * own, so the first installation really happens and shipped data may be changed. Not an {@code *IT}: H2 only; the
 * database-specific part (constraints, concurrent installation) is covered by {@code ShippedUnitsIT}.
 */
class UnitsBootstrapStartTest {

    @Test // FM-U-7, Q-I18N-7: first installation in German, with the global conversions
    void firstStart_createsTheShippedDataInTheInstallationLanguage() {
        try (ConfigurableApplicationContext context = start(newDatabase(), "de")) {
            List<UnitView> units = context.getBean(UnitService.class)
                    .list(new UnitFilter(null, null, null), PageRequest.of(0, 50, Sort.by("id"))).getContent();

            assertThat(units).extracting(UnitView::name).containsExactly("Gramm", "Kilogramm", "Milliliter", "Liter",
                    "Stück", "Packung", "Dose", "Glas", "Flasche", "Bund", "Knolle", "Zehe", "Portion", "Esslöffel",
                    "Teelöffel", "Tasse", "Prise");
            assertThat(units).extracting(UnitView::abbreviation).containsExactly("g", "kg", "ml", "l", "St.", "Pck.",
                    "Ds.", "Gl.", "Fl.", "Bd.", "Kn.", "Zehe", "Port.", "EL", "TL", "Tasse", "Pr.");
            assertThat(units.get(5).namePlural()).isEqualTo("Packungen");
            assertThat(units).allMatch(UnitView::active);
            UnitConversionResolver resolver = context.getBean(UnitConversionResolver.class);
            ConversionResult tablespoon = resolver.resolve(BigDecimal.ONE, id(context, ShippedUnit.TABLESPOON),
                    id(context, ShippedUnit.TEASPOON), ConversionContext.global());
            assertThat(tablespoon.result()).isEqualByComparingTo("3");
            assertThat(tablespoon.steps()).extracting(step -> step.toUnit().abbreviation()).containsExactly("ml", "TL");
            assertThat(context.getBean(UnitConversionRepository.class).count())
                    .isEqualTo(ShippedConversion.values().length);
        }
    }

    @Test // FM-U-7, Q-I18N-7: renamed shipped units keep their names, deleted ones do not come back
    void changedShippedData_survivesARestart() {
        String database = newDatabase();
        try (ConfigurableApplicationContext context = start(database, "en")) {
            UnitService units = context.getBean(UnitService.class);
            UnitView gram = units.findShipped(ShippedUnit.GRAM).orElseThrow();
            units.update(gram.id(), gram.version(), new UnitDraft("Gramme", "Grammes", "gr", gram.kind(),
                    gram.decimals(), null, true));
            UnitView pinch = units.findShipped(ShippedUnit.PINCH).orElseThrow();
            units.delete(pinch.id(), pinch.version());
            UnitConversionService conversions = context.getBean(UnitConversionService.class);
            ConversionView cup = conversions.list(new ConversionFilter(id(context, ShippedUnit.CUP), null, null, null),
                    PageRequest.of(0, 5)).getContent().getFirst();
            conversions.delete(cup.id(), cup.version());
        }

        try (ConfigurableApplicationContext restarted = start(database, "de")) {
            UnitService units = restarted.getBean(UnitService.class);

            assertThat(units.findShipped(ShippedUnit.GRAM)).hasValueSatisfying(
                    gram -> assertThat(gram.name()).isEqualTo("Gramme"));
            assertThat(units.findShipped(ShippedUnit.PINCH)).isEmpty();
            assertThat(restarted.getBean(UnitRepository.class).count()).isEqualTo(ShippedUnit.values().length - 1);
            assertThat(restarted.getBean(UnitConversionRepository.class).count())
                    .isEqualTo(ShippedConversion.values().length - 1);
        }
    }

    private static long id(ConfigurableApplicationContext context, ShippedUnit shipped) {
        return context.getBean(UnitService.class).findShipped(shipped).orElseThrow().id();
    }

    private static String newDatabase() {
        return "jdbc:h2:mem:units-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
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
