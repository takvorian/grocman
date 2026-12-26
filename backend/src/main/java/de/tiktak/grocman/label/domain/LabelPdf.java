package de.tiktak.grocman.label.domain;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDFormContentStream;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.interactive.viewerpreferences.PDViewerPreferences;
import org.apache.pdfbox.util.Matrix;
import org.springframework.stereotype.Component;

/**
 * Draws label sheets as PDF in exact millimetres (FM-QR-4). Codes and frames are vector graphics, the font is embedded.
 * The document asks the viewer not to scale when printing; whether it obeys is up to the viewer (W27.4).
 */
@Component
class LabelPdf {

    private static final double POINTS_PER_MM = 1 / LabelGeometry.MM_PER_POINT;
    private static final double FRAME_WIDTH_MM = 0.1;
    private static final float BLACK = 0;
    private static final float GRAY = 0.5f;

    private final LabelFont font;

    LabelPdf(LabelFont font) {
        this.font = font;
    }

    /** What is drawn on the pages of a document. */
    @FunctionalInterface
    private interface Drawing {
        void drawOn(PDDocument document) throws IOException;
    }

    byte[] labels(LabelPrint print) {
        return document(document -> {
            PDFont embedded = font.embedIn(document);
            Map<Long, PDFormXObject> codes = new HashMap<>();
            for (LabelSheet sheet : print.sheets()) {
                try (Sheet page = new Sheet(document, print.spec())) {
                    for (LabelSheet.PlacedLabel label : sheet.labels()) {
                        PDFormXObject code = codes.get(label.productId());
                        if (code == null) {
                            code = code(document, label.productId());
                            codes.put(label.productId(), code);
                        }
                        page.draw(print, label, code, embedded);
                    }
                }
            }
        });
    }

    byte[] testPage(LabelSpec spec) {
        return document(document -> {
            try (Sheet page = new Sheet(document, spec)) {
                for (int position = 1; position <= spec.labelsPerSheet(); position++) {
                    page.drawFrame(position);
                }
            }
        });
    }

    private static byte[] document(Drawing drawing) {
        try (PDDocument document = new PDDocument()) {
            PDViewerPreferences preferences = new PDViewerPreferences(new COSDictionary());
            preferences.setPrintScaling(PDViewerPreferences.PRINT_SCALING.None);
            document.getDocumentCatalog().setViewerPreferences(preferences);
            drawing.drawOn(document);
            ByteArrayOutputStream content = new ByteArrayOutputStream();
            document.save(content);
            return content.toByteArray();
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
    }

    /**
     * The code of a product, one unit per module, drawn once and used by all its labels. All bars are one path: drawn
     * one by one, viewers could show fine white lines between them.
     */
    private static PDFormXObject code(PDDocument document, long productId) throws IOException {
        QrCode code = new QrCode(LabelCodes.ofProduct(productId));
        PDFormXObject form = new PDFormXObject(document);
        form.setBBox(new PDRectangle(code.size(), code.size()));
        try (PDFormContentStream content = new PDFormContentStream(form)) {
            content.setNonStrokingColor(BLACK);
            for (QrCode.Bar bar : code.bars()) {
                content.addRect(bar.column(), code.size() - bar.row() - 1, bar.length(), 1);
            }
            content.fill();
        }
        return form;
    }

    /** One page; takes millimetres from the top left, PDF counts points from the bottom left. */
    private static final class Sheet implements AutoCloseable {

        private final LabelSpec spec;
        private final LabelGeometry geometry;
        private final PDPageContentStream content;

        Sheet(PDDocument document, LabelSpec spec) throws IOException {
            this.spec = spec;
            this.geometry = new LabelGeometry(spec);
            PDPage page = new PDPage(new PDRectangle(points(spec.pageWidth().doubleValue()),
                    points(spec.pageHeight().doubleValue())));
            document.addPage(page);
            content = new PDPageContentStream(document, page);
        }

        void draw(LabelPrint print, LabelSheet.PlacedLabel label, PDFormXObject code, PDFont font)
                throws IOException {
            double labelX = geometry.labelX(label.position());
            double labelY = geometry.labelY(label.position());
            if (spec.showBorder()) {
                drawFrame(label.position());
            }
            double codeSize = spec.qrSize().doubleValue();
            float scale = points(codeSize) / code.getBBox().getWidth();
            content.saveGraphicsState();
            content.transform(new Matrix(scale, 0, 0, scale, points(labelX + print.codeX()),
                    fromBottom(labelY + print.codeY() + codeSize)));
            content.drawForm(code);
            content.restoreGraphicsState();
            for (LabelLine line : label.lines()) {
                content.beginText();
                content.setFont(font, spec.fontSize().floatValue());
                content.newLineAtOffset(points(labelX + line.x()), fromBottom(labelY + line.baseline()));
                content.showText(line.printed());
                content.endText();
            }
        }

        void drawFrame(int position) throws IOException {
            double height = spec.labelHeight().doubleValue();
            content.setStrokingColor(GRAY);
            content.setLineWidth(points(FRAME_WIDTH_MM));
            content.addRect(points(geometry.labelX(position)), fromBottom(geometry.labelY(position) + height),
                    points(spec.labelWidth().doubleValue()), points(height));
            content.stroke();
        }

        private float fromBottom(double millimetresFromTop) {
            return points(spec.pageHeight().doubleValue() - millimetresFromTop);
        }

        private static float points(double millimetres) {
            return (float) (millimetres * POINTS_PER_MM);
        }

        @Override
        public void close() throws IOException {
            content.close();
        }
    }
}
