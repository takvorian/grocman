package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.label.persistence.LabelFormatRepository;
import de.tiktak.grocman.masterdata.domain.ProductLabel;
import de.tiktak.grocman.masterdata.domain.ProductLookup;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;

/**
 * Batch print and test page (FM-QR-3 to FM-QR-5). {@link #plan} decides everything; {@link #print} only draws it, so
 * the preview cannot differ from the PDF. Nothing is stored, and no database connection is held while drawing.
 */
@Service
public class LabelPrintService {

    /** Most labels of one print. */
    public static final int MAX_LABELS = 2000;

    private static final String FORMAT_FIELD = "formatId";
    private static final String START_FIELD = "startPosition";
    private static final String ITEMS_FIELD = "items";

    private final LabelFormatRepository formats;
    private final ProductLookup products;
    private final LabelFont font;
    private final LabelPdf pdf;

    LabelPrintService(LabelFormatRepository formats, ProductLookup products, LabelFont font, LabelPdf pdf) {
        this.formats = formats;
        this.products = products;
        this.font = font;
        this.pdf = pdf;
    }

    /**
     * Places the labels in the order of the items.
     *
     * @param startPosition place of the first label on the first sheet, from 1
     * @throws ValidationException 400 {@code UNKNOWN_ID} or {@code REFERENCE_INACTIVE} on the format,
     *     {@code UNKNOWN_ID} on a product, {@code MAX} on a start position beyond the sheet, {@code TOO_MANY_LABELS},
     *     and what a product refuses as label text on an unsaved one
     */
    public LabelPrint plan(long formatId, int startPosition, List<PrintItem> items) {
        LabelSpec spec = printableFormat(formatId).getSpec();
        Map<Long, ProductLabel> labels = products.findLabels(items.stream().map(PrintItem::productId).toList());
        int total = items.stream().mapToInt(PrintItem::copies).sum();
        requireValid(spec, startPosition, items, labels, total);
        LabelGeometry geometry = new LabelGeometry(spec);
        return new LabelPrint(spec, geometry.codeX(), geometry.codeY(), total,
                sheets(spec, startPosition, items, linesOfItems(geometry, spec, items, labels)));
    }

    /**
     * The PDF of {@link #plan}. It prints stored label texts only: a label on the shelf says what the product says.
     *
     * @throws ValidationException 400 as for {@link #plan}, and {@code LABEL_TEXT_UNSAVED} on an item with a text
     */
    public byte[] print(long formatId, int startPosition, List<PrintItem> items) {
        List<FieldViolation> unsaved = IntStream.range(0, items.size())
                .filter(index -> items.get(index).unsavedLabelText() != null)
                .mapToObj(index -> new FieldViolation(labelTextField(index), ErrorCodes.FIELD_LABEL_TEXT_UNSAVED))
                .toList();
        if (!unsaved.isEmpty()) {
            throw new ValidationException(unsaved);
        }
        return pdf.labels(plan(formatId, startPosition, items));
    }

    /**
     * The frames of all labels of a format as PDF, active or not (FM-QR-5).
     *
     * @throws NotFoundException 404 when the format does not exist
     */
    public byte[] testPage(long formatId) {
        LabelFormat format = formats.findById(formatId)
                .orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
        return pdf.testPage(format.getSpec());
    }

    private LabelFormat printableFormat(long id) {
        LabelFormat format = formats.findById(id).orElseThrow(() -> new ValidationException(
                new FieldViolation(FORMAT_FIELD, ErrorCodes.FIELD_UNKNOWN_ID)));
        if (!format.isActive()) {
            throw new ValidationException(new FieldViolation(FORMAT_FIELD, ErrorCodes.FIELD_REFERENCE_INACTIVE));
        }
        return format;
    }

    private static void requireValid(LabelSpec spec, int startPosition, List<PrintItem> items,
            Map<Long, ProductLabel> labels, int total) {
        List<FieldViolation> violations = new ArrayList<>(UnknownProducts.violations(items, labels));
        for (int index = 0; index < items.size(); index++) {
            String text = items.get(index).unsavedLabelText();
            if (text != null) {
                ProductLabel.violation(labelTextField(index), text).ifPresent(violations::add);
            }
        }
        if (startPosition > spec.labelsPerSheet()) {
            violations.add(new FieldViolation(START_FIELD, ErrorCodes.FIELD_MAX, spec.labelsPerSheet()));
        }
        if (total > MAX_LABELS) {
            violations.add(new FieldViolation(ITEMS_FIELD, ErrorCodes.FIELD_TOO_MANY_LABELS, MAX_LABELS));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }

    private static String labelTextField(int index) {
        return ITEMS_FIELD + "[" + index + "].labelText";
    }

    /** The lines of each item, in the order of the items; equal texts are wrapped once. */
    private List<List<LabelLine>> linesOfItems(LabelGeometry geometry, LabelSpec spec, List<PrintItem> items,
            Map<Long, ProductLabel> labels) {
        Map<String, List<LabelLine>> linesByText = new HashMap<>();
        return items.stream().map(item -> {
            ProductLabel stored = labels.get(item.productId());
            ProductLabel label = item.unsavedLabelText() == null ? stored
                    : stored.withLabelText(item.unsavedLabelText());
            return linesByText.computeIfAbsent(label.printedText(), text -> lines(geometry, spec, text));
        }).toList();
    }

    private List<LabelLine> lines(LabelGeometry geometry, LabelSpec spec, String labelText) {
        String text = font.printable(labelText);
        boolean rightToLeft = VisualOrder.isRightToLeft(text);
        double fontSize = spec.fontSize().doubleValue();
        List<String> lines = LabelText.wrap(text, spec.textLines(), line ->
                font.extent(VisualOrder.of(line, rightToLeft, font), fontSize).width() <= geometry.textWidth());
        return geometry.place(lines, rightToLeft, font);
    }

    private static List<LabelSheet> sheets(LabelSpec spec, int startPosition, List<PrintItem> items,
            List<List<LabelLine>> lines) {
        List<Integer> labels = IntStream.range(0, items.size()).boxed()
                .flatMap(index -> Collections.nCopies(items.get(index).copies(), index).stream()).toList();
        List<LabelSheet> sheets = new ArrayList<>();
        int skipped = startPosition - 1;
        int printed = 0;
        while (printed < labels.size()) {
            int count = Math.min(spec.labelsPerSheet() - skipped, labels.size() - printed);
            List<LabelSheet.PlacedLabel> placed = new ArrayList<>();
            for (int offset = 0; offset < count; offset++) {
                int item = labels.get(printed + offset);
                placed.add(new LabelSheet.PlacedLabel(skipped + offset + 1, items.get(item).productId(),
                        lines.get(item)));
            }
            sheets.add(new LabelSheet(sheets.size() + 1, skipped, placed, spec.labelsPerSheet() - skipped - count));
            printed += count;
            skipped = 0;
        }
        return sheets;
    }
}
