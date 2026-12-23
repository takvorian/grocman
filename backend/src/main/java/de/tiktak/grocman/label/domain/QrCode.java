package de.tiktak.grocman.label.domain;

import com.google.zxing.WriterException;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.google.zxing.qrcode.encoder.ByteMatrix;
import com.google.zxing.qrcode.encoder.Encoder;
import java.util.ArrayList;
import java.util.List;

/** A QR code with error correction M (FM-QR-6) as squares ("modules"), without its quiet zone. */
final class QrCode {

    /** Free modules a reader needs on every side (ISO/IEC 18004). */
    static final int QUIET_ZONE_MODULES = 4;
    /** Modules per side of the smallest QR code (version 1). */
    static final int MIN_MODULES = 21;

    private final ByteMatrix modules;

    QrCode(String content) {
        try {
            modules = Encoder.encode(content, ErrorCorrectionLevel.M).getMatrix();
        } catch (WriterException tooLong) {
            throw new IllegalArgumentException("No QR code can hold this text", tooLong);
        }
    }

    /** Modules per side. */
    int size() {
        return modules.getWidth();
    }

    boolean isDark(int column, int row) {
        return modules.get(column, row) == 1;
    }

    /** The dark modules as bars, each as long as possible, row by row from the top. */
    List<Bar> bars() {
        List<Bar> bars = new ArrayList<>();
        for (int row = 0; row < size(); row++) {
            int column = 0;
            while (column < size()) {
                int start = column;
                while (column < size() && isDark(column, row)) {
                    column++;
                }
                if (column > start) {
                    bars.add(new Bar(start, row, column - start));
                } else {
                    column++;
                }
            }
        }
        return bars;
    }

    /** {@code length} dark modules side by side. */
    record Bar(int column, int row, int length) {
    }
}
