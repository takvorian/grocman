package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.ProductSuggestion.Amount;
import de.tiktak.grocman.barcode.domain.ProductSuggestion.Nutrition;
import de.tiktak.grocman.barcode.domain.ProductSuggestion.Source;
import de.tiktak.grocman.barcode.domain.SearchResult.Hit;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.SimilarNameService;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Matches what a service knows with the units and product groups of the installation (FM-BC-2). */
@Service
public class SuggestionService {

    /** How a unit is usually abbreviated, for an installation that replaced the shipped one. */
    private static final Map<ShippedUnit, String> ABBREVIATIONS = Map.of(ShippedUnit.GRAM, "g",
            ShippedUnit.KILOGRAM, "kg", ShippedUnit.MILLILITRE, "ml", ShippedUnit.LITRE, "l");

    private final UnitService units;
    private final SimilarNameService similarNames;

    SuggestionService(UnitService units, SimilarNameService similarNames) {
        this.units = units;
        this.similarNames = similarNames;
    }

    @Transactional(readOnly = true)
    public ProductSuggestion suggestion(Hit hit) {
        ServiceProduct product = hit.product();
        List<String> categories = product.categories();
        BarcodeLookupProvider service = hit.source().provider();
        return new ProductSuggestion(product.name(), product.brand(), product.content(),
                Optional.ofNullable(product.content()).flatMap(ContentText::read)
                        .flatMap(content -> amount(content.amount(), content.unit())).orElse(null),
                categories.isEmpty() ? null : categories.getFirst(),
                similarNames.productGroup(categories).orElse(null),
                Optional.ofNullable(product.nutrition()).flatMap(this::nutrition).orElse(null),
                product.pictureAddress(), new Source(hit.source().name(), product.productAddress(),
                        service.dataLicence(), service.pictureLicence()));
    }

    private Optional<Nutrition> nutrition(ServiceNutrition stated) {
        return amount(BigDecimal.valueOf(ServiceNutrition.REFERENCE_AMOUNT),
                stated.perMillilitres() ? ShippedUnit.MILLILITRE : ShippedUnit.GRAM)
                .map(reference -> new Nutrition(reference, stated.values()));
    }

    private Optional<Amount> amount(BigDecimal amount, ShippedUnit shipped) {
        return units.findShipped(shipped)
                .map(unit -> new UnitSummary(unit.id(), unit.name(), unit.namePlural(), unit.abbreviation(),
                        unit.decimals(), unit.active()))
                .or(() -> Optional.ofNullable(ABBREVIATIONS.get(shipped)).flatMap(units::findByAbbreviation))
                .filter(UnitSummary::active).map(unit -> new Amount(amount, unit));
    }
}
