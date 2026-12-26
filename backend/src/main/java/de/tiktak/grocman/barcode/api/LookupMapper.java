package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.Licence;
import de.tiktak.grocman.barcode.domain.LookupAttempt;
import de.tiktak.grocman.barcode.domain.LookupSourceView;
import de.tiktak.grocman.barcode.domain.LookupView;
import de.tiktak.grocman.barcode.domain.ProductSuggestion;
import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.masterdata.domain.NutritionValues;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps the results of the barcode lookup. */
@Component
public class LookupMapper {

    LookupResponse toResponse(LookupView view) {
        return new LookupResponse(view.code(), view.status(), toRef(view.product()), toResponse(view.suggestion()),
                view.similarProducts().stream().map(LookupMapper::toRef).toList(),
                view.attempts().stream().map(LookupMapper::toResponse).toList());
    }

    LookupSourceResponse toResponse(LookupSourceView view) {
        return new LookupSourceResponse(view.part(), view.barcode(), view.service(), view.productAddress(),
                toResponse(view.licence()), view.takenAt());
    }

    @Nullable ProductSuggestionResponse toResponse(@Nullable ProductSuggestion suggestion) {
        if (suggestion == null) {
            return null;
        }
        ProductSuggestion.Source source = suggestion.source();
        return new ProductSuggestionResponse(suggestion.name(), suggestion.brand(), suggestion.contentText(),
                toResponse(suggestion.content()), suggestion.category(), toRef(suggestion.productGroup()),
                toResponse(suggestion.nutrition()), suggestion.pictureAddress(),
                new SuggestionSourceResponse(source.service(), source.productAddress(),
                        toResponse(source.dataLicence()), toResponse(source.pictureLicence())));
    }

    @Nullable LicenceResponse toResponse(@Nullable Licence licence) {
        return licence == null ? null : new LicenceResponse(licence.name(), licence.address());
    }

    private static LookupAttemptResponse toResponse(LookupAttempt attempt) {
        return new LookupAttemptResponse(attempt.service(), attempt.result(), attempt.failure(), attempt.cached());
    }

    private static @Nullable Ref toRef(@Nullable RecordRef record) {
        return record == null ? null : new Ref(record.id(), record.name());
    }

    private static @Nullable SuggestedAmountResponse toResponse(ProductSuggestion.@Nullable Amount amount) {
        if (amount == null) {
            return null;
        }
        UnitSummary unit = amount.unit();
        return new SuggestedAmountResponse(amount.amount(), new SuggestedUnitResponse(unit.id(), unit.name(),
                unit.namePlural(), unit.abbreviation(), unit.decimals()));
    }

    private static @Nullable SuggestedNutritionResponse toResponse(ProductSuggestion.@Nullable Nutrition nutrition) {
        if (nutrition == null) {
            return null;
        }
        NutritionValues values = nutrition.values();
        return new SuggestedNutritionResponse(toResponse(nutrition.reference()), nutrition.stated(),
                values.energyKcal(), values.fat(),
                values.saturatedFat(), values.carbohydrates(), values.sugar(), values.fibre(), values.protein(),
                values.salt());
    }
}
