package de.tiktak.grocman.label.domain;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDVectorFont;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.util.Matrix;
import org.apache.pdfbox.util.Vector;

/** Reads label sheets back from the PDF: everything drawn, in millimetres from the top left of its page. */
public final class PrintedSheets {

    private static final double MM = 25.4 / 72;
    private static final int DPI = 600;

    /** A text as drawn in one piece; {@code ink} encloses the outlines of all its characters. */
    public record Text(String text, double x, double baseline, double width, double fontSize, boolean embedded,
            Rectangle2D ink) {
    }

    /** One page: filled shapes (codes), stroked rectangles (frames) and texts. */
    public record Page(double width, double height, List<Rectangle2D> codes, List<Rectangle2D> frames,
            List<Text> texts) {
    }

    private PrintedSheets() {
    }

    public static List<Page> read(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            List<Page> pages = new ArrayList<>();
            for (PDPage page : document.getPages()) {
                Reader reader = new Reader(page);
                reader.processPage(page);
                pages.add(new Page(page.getMediaBox().getWidth() * MM, page.getMediaBox().getHeight() * MM,
                        reader.codes, reader.frames, reader.texts));
            }
            return pages;
        }
    }

    /** The page as a viewer shows it, at {@value #DPI} dpi. */
    public static BufferedImage render(byte[] pdf, int page) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFRenderer(document).renderImageWithDPI(page, DPI);
        }
    }

    /** The part of a rendered page around {@code area} (millimetres), {@code margin} wider on every side. */
    public static BufferedImage cut(BufferedImage page, Rectangle2D area, double margin) {
        double scale = DPI / 25.4;
        return page.getSubimage((int) Math.round((area.getX() - margin) * scale),
                (int) Math.round((area.getY() - margin) * scale),
                (int) Math.round((area.getWidth() + 2 * margin) * scale),
                (int) Math.round((area.getHeight() + 2 * margin) * scale));
    }

    /** Reads a QR code as a scanner does; fails when it cannot be read. */
    public static Result decode(BufferedImage image) throws Exception {
        int[] pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(
                new RGBLuminanceSource(image.getWidth(), image.getHeight(), pixels))));
    }

    private static final class Reader extends PDFGraphicsStreamEngine {

        private final double pageHeight;
        private final List<Rectangle2D> codes = new ArrayList<>();
        private final List<Rectangle2D> frames = new ArrayList<>();
        private final List<Text> texts = new ArrayList<>();
        private final Path2D path = new Path2D.Double();
        private StringBuilder text;
        private double textX;
        private double textEnd;
        private double baseline;
        private double fontSize;
        private boolean embedded;
        private Rectangle2D ink;

        Reader(PDPage page) {
            super(page);
            pageHeight = page.getMediaBox().getHeight();
        }

        private Rectangle2D takePath() {
            Rectangle2D bounds = path.getBounds2D();
            path.reset();
            return new Rectangle2D.Double(bounds.getX() * MM, (pageHeight - bounds.getMaxY()) * MM,
                    bounds.getWidth() * MM, bounds.getHeight() * MM);
        }

        @Override
        public void appendRectangle(Point2D p0, Point2D p1, Point2D p2, Point2D p3) {
            path.append(new Rectangle2D.Double(Math.min(p0.getX(), p2.getX()), Math.min(p0.getY(), p2.getY()),
                    Math.abs(p2.getX() - p0.getX()), Math.abs(p2.getY() - p0.getY())), false);
        }

        @Override
        public void fillPath(int windingRule) {
            codes.add(takePath());
        }

        @Override
        public void strokePath() {
            frames.add(takePath());
        }

        @Override
        public void beginText() {
            text = new StringBuilder();
            ink = null;
        }

        @Override
        protected void showGlyph(Matrix matrix, PDFont font, int code, Vector displacement) throws IOException {
            if (text.isEmpty()) {
                textX = matrix.getTranslateX() * MM;
                baseline = (pageHeight - matrix.getTranslateY()) * MM;
                fontSize = matrix.getScalingFactorX();
                embedded = font.isEmbedded();
            }
            text.append(font.toUnicode(code));
            addInk(matrix, font, code);
            textEnd = (matrix.getTranslateX() + displacement.getX() * matrix.getScalingFactorX()) * MM;
        }

        private void addInk(Matrix matrix, PDFont font, int code) throws IOException {
            Path2D outline = ((PDVectorFont) font).getNormalizedPath(code);
            if (outline.getCurrentPoint() == null) {
                return;
            }
            AffineTransform toPage = matrix.createAffineTransform();
            toPage.concatenate(font.getFontMatrix().createAffineTransform());
            Rectangle2D points = outline.createTransformedShape(toPage).getBounds2D();
            Rectangle2D glyph = new Rectangle2D.Double(points.getX() * MM, (pageHeight - points.getMaxY()) * MM,
                    points.getWidth() * MM, points.getHeight() * MM);
            ink = ink == null ? glyph : ink.createUnion(glyph);
        }

        @Override
        public void endText() {
            texts.add(new Text(text.toString(), textX, baseline, textEnd - textX, fontSize, embedded, ink));
        }

        @Override
        public Point2D getCurrentPoint() {
            return path.getCurrentPoint();
        }

        @Override
        public void drawImage(PDImage image) {
            throw new AssertionError("Labels hold no bitmaps");
        }

        @Override
        public void clip(int windingRule) {
            throw new AssertionError("Nothing is clipped");
        }

        @Override
        public void moveTo(float x, float y) {
            path.moveTo(x, y);
        }

        @Override
        public void lineTo(float x, float y) {
            path.lineTo(x, y);
        }

        @Override
        public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {
            path.curveTo(x1, y1, x2, y2, x3, y3);
        }

        @Override
        public void closePath() {
            path.closePath();
        }

        @Override
        public void endPath() {
            path.reset();
        }

        @Override
        public void fillAndStrokePath(int windingRule) {
            throw new AssertionError("Not used");
        }

        @Override
        public void shadingFill(COSName shadingName) {
            throw new AssertionError("Not used");
        }
    }
}
