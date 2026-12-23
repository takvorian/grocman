package de.tiktak.grocman.label.api;

import de.tiktak.grocman.label.domain.LabelFormatDraft;
import de.tiktak.grocman.label.domain.LabelFormatView;
import de.tiktak.grocman.label.domain.LabelSpec;
import org.springframework.stereotype.Component;

/** Maps label format requests and views. */
@Component
public class LabelFormatMapper {

    public LabelFormatDraft toDraft(LabelFormatCreateRequest request) {
        return new LabelFormatDraft(request.name(), new LabelSpec(request.pageWidth(), request.pageHeight(),
                request.marginTop(), request.marginLeft(), request.columns(), request.rows(), request.labelWidth(),
                request.labelHeight(), request.gapHorizontal(), request.gapVertical(), request.qrSize(),
                request.textLines(), request.fontSize(), request.layout(), request.showBorder()), request.active());
    }

    public LabelFormatDraft toDraft(LabelFormatUpdateRequest request) {
        return new LabelFormatDraft(request.name(), new LabelSpec(request.pageWidth(), request.pageHeight(),
                request.marginTop(), request.marginLeft(), request.columns(), request.rows(), request.labelWidth(),
                request.labelHeight(), request.gapHorizontal(), request.gapVertical(), request.qrSize(),
                request.textLines(), request.fontSize(), request.layout(), request.showBorder()), request.active());
    }

    public LabelFormatResponse toResponse(LabelFormatView view) {
        LabelSpec spec = view.spec();
        return new LabelFormatResponse(view.id(), view.version(), view.name(), spec.pageWidth(), spec.pageHeight(),
                spec.marginTop(), spec.marginLeft(), spec.columns(), spec.rows(), spec.labelWidth(),
                spec.labelHeight(), spec.gapHorizontal(), spec.gapVertical(), spec.qrSize(), spec.textLines(),
                spec.fontSize(), spec.layout(), spec.showBorder(), view.system(), view.active());
    }
}
