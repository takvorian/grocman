package de.tiktak.grocman.label.api;

import de.tiktak.grocman.label.domain.LabelLine;
import de.tiktak.grocman.label.domain.LabelPrint;
import de.tiktak.grocman.label.domain.LabelSheet;
import de.tiktak.grocman.label.domain.PrintItem;
import de.tiktak.grocman.label.domain.PrintListEntryView;
import de.tiktak.grocman.masterdata.domain.ProductLabel;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps batch prints and print lists. */
@Component
public class LabelMapper {

    private static final int MILLIMETRE_DECIMALS = 3;

    public List<PrintItem> toItems(List<LabelItemRequest> items) {
        return items.stream().map(item -> new PrintItem(item.productId(), item.copies())).toList();
    }

    public List<PrintItem> toPrintItems(List<LabelPrintItemRequest> items) {
        return items.stream().map(item -> new PrintItem(item.productId(), item.copies(), item.labelText())).toList();
    }

    public LabelPreviewResponse toResponse(LabelPrint print) {
        return new LabelPreviewResponse(print.totalLabels(), millimetres(print.codeX()), millimetres(print.codeY()),
                print.spec().qrSize(), print.sheets().stream().map(LabelMapper::toResponse).toList());
    }

    public PrintListResponse toResponse(List<PrintListEntryView> entries) {
        return new PrintListResponse(entries.stream().map(this::toResponse).toList(),
                entries.stream().mapToInt(PrintListEntryView::copies).sum());
    }

    public PrintListEntryResponse toResponse(PrintListEntryView entry) {
        ProductLabel product = entry.product();
        return new PrintListEntryResponse(entry.id(), entry.version(), new PrintListProductResponse(product.id(),
                product.version(), product.name(), product.labelText(), product.active()), entry.copies());
    }

    private static LabelSheetResponse toResponse(LabelSheet sheet) {
        return new LabelSheetResponse(sheet.number(), sheet.skipped(), sheet.free(), sheet.labels().stream()
                .map(label -> new PlacedLabelResponse(label.position(), label.productId(),
                        label.lines().stream().map(LabelMapper::toResponse).toList()))
                .toList());
    }

    private static LabelLineResponse toResponse(LabelLine line) {
        return new LabelLineResponse(line.text(), line.rightToLeft(), millimetres(line.x()),
                millimetres(line.baseline()), millimetres(line.width()));
    }

    private static BigDecimal millimetres(double value) {
        return BigDecimal.valueOf(value).setScale(MILLIMETRE_DECIMALS, RoundingMode.HALF_UP);
    }
}
