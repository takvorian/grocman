package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.masterdata.domain.ProductBarcodeService;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.ScannedCode;
import de.tiktak.grocman.masterdata.domain.SimilarNameService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Finds out what a scanned barcode is (FM-P-5): first among the own products, then at the services. Changes nothing but
 * the cache, and runs outside any transaction: the services may take seconds.
 */
@Service
public class BarcodeLookupService {

    static final String CODE_FIELD = "code";
    private static final int MOST_SIMILAR_PRODUCTS = 5;

    private final ProductBarcodeService barcodes;
    private final ProviderSearch services;
    private final SuggestionService suggestions;
    private final SimilarNameService similarNames;

    BarcodeLookupService(ProductBarcodeService barcodes, ProviderSearch services, SuggestionService suggestions,
            SimilarNameService similarNames) {
        this.barcodes = barcodes;
        this.services = services;
        this.suggestions = suggestions;
        this.similarNames = similarNames;
    }

    /**
     * @param refresh ask the services even if their answer is known ("search again", D34 (d))
     * @throws de.tiktak.grocman.common.error.ValidationException 400 on {@code code} for a text no barcode can be
     */
    public LookupView lookup(String entered, boolean refresh) {
        ScannedCode code = ScannedCode.of(CODE_FIELD, entered);
        Optional<RecordRef> known = barcodes.findByCode(code.text())
                .map(barcode -> new RecordRef(barcode.product().id(), barcode.product().name()));
        if (known.isPresent()) {
            return LookupView.without(code.text(), LookupStatus.KNOWN, known.get(), List.of());
        }
        if (!code.articleNumber()) {
            return LookupView.without(code.text(), LookupStatus.NOT_SEARCHABLE, null, List.of());
        }
        SearchResult result = services.search(code, refresh);
        return result.hit().map(hit -> found(code, hit, result.attempts()))
                .orElseGet(() -> LookupView.without(code.text(), statusWithoutHit(result.attempts()), null,
                        result.attempts()));
    }

    private LookupView found(ScannedCode code, SearchResult.Hit hit, List<LookupAttempt> attempts) {
        List<String> names = new ArrayList<>(List.of(hit.product().name()));
        if (hit.product().brand() != null) {
            names.add(hit.product().brand() + " " + hit.product().name());
        }
        return new LookupView(code.text(), LookupStatus.FOUND, null, suggestions.suggestion(hit),
                similarNames.products(names, MOST_SIMILAR_PRODUCTS), attempts);
    }

    private static LookupStatus statusWithoutHit(List<LookupAttempt> attempts) {
        if (attempts.isEmpty()) {
            return LookupStatus.NO_SERVICE;
        }
        return attempts.stream().anyMatch(attempt -> attempt.result() == AttemptResult.FAILED)
                ? LookupStatus.UNAVAILABLE : LookupStatus.NOT_FOUND;
    }
}
