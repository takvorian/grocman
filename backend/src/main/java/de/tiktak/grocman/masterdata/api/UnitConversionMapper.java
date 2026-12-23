package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.masterdata.domain.ConversionDraft;
import de.tiktak.grocman.masterdata.domain.ConversionResult;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps conversion requests, views and resolutions. */
@Component
public class UnitConversionMapper {

    private final UnitMapper units;

    public UnitConversionMapper(UnitMapper units) {
        this.units = units;
    }

    public ConversionResponse toResponse(ConversionView view) {
        return new ConversionResponse(view.id(), view.version(), view.scope(), ref(view.product()),
                ref(view.barcode()), units.toRef(view.fromUnit()), units.toRef(view.toUnit()), view.factor(),
                view.note());
    }

    public ConversionResolutionResponse toResponse(ConversionResult result) {
        return new ConversionResolutionResponse(result.amount(), units.toRef(result.fromUnit()),
                units.toRef(result.toUnit()), result.result(), result.steps().stream().map(this::toResponse).toList());
    }

    public ConversionDraft toDraft(ConversionCreateRequest request) {
        return new ConversionDraft(request.fromUnitId(), request.toUnitId(), request.factor(), request.note());
    }

    public ConversionDraft toDraft(ConversionUpdateRequest request) {
        return new ConversionDraft(request.fromUnitId(), request.toUnitId(), request.factor(), request.note());
    }

    private static @Nullable Ref ref(@Nullable RecordRef record) {
        return record == null ? null : new Ref(record.id(), record.name());
    }

    private ConversionStepResponse toResponse(ConversionResult.ResolvedStep step) {
        return new ConversionStepResponse(units.toRef(step.fromUnit()), units.toRef(step.toUnit()),
                step.conversionId(), step.factor(), step.inverse(), step.level());
    }
}
