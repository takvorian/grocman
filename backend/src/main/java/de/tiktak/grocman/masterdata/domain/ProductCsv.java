package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.CsvFormat;
import de.tiktak.grocman.common.text.PropertiesFormat;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.file.domain.FileService;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The CSV file of products as read (W06.5): known columns, each once, and a cell of text for every column of every
 * row. What the cells mean is not looked at here.
 */
record ProductCsv(CsvFormat.Dialect dialect, List<Row> rows) {

    /** Most products of one file, exported or imported. */
    static final int MAX_ROWS = 2_000;

    /**
     * One product of the file.
     *
     * @param number its row in a spreadsheet, the header being 1
     * @param cells the text per column of the file, without the apostrophe that neutralised a formula
     */
    record Row(int number, Map<ProductColumn, String> cells) {

        boolean isEmpty(ProductColumn column) {
            return UniqueNames.isBlank(cells.getOrDefault(column, ""));
        }
    }

    /** @throws ValidationException 400 on {@code file} for a file that cannot be read as a whole */
    static ProductCsv read(byte[] content) {
        CsvFormat.Table table = parse(content);
        if (table.lines().isEmpty()) {
            throw refused(ErrorCodes.FIELD_FILE_EMPTY);
        }
        List<ProductColumn> columns = columns(withoutTrailingBlanks(table.lines().getFirst().cells()));
        List<Row> rows = table.lines().stream().skip(1).map(line -> row(line, columns)).toList();
        return new ProductCsv(table.dialect(), rows);
    }

    private static CsvFormat.Table parse(byte[] content) {
        try {
            return CsvFormat.read(content, MAX_ROWS + 1);
        } catch (CsvFormat.TooManyLinesException tooMany) {
            throw refused(ErrorCodes.FIELD_CSV_TOO_MANY_ROWS, MAX_ROWS);
        } catch (PropertiesFormat.UnreadableException unreadable) {
            throw refused(ErrorCodes.FIELD_CSV_UNREADABLE);
        }
    }

    private static List<ProductColumn> columns(List<String> headers) {
        List<ProductColumn> columns = new ArrayList<>();
        for (int index = 0; index < headers.size(); index++) {
            int position = index + 1;
            ProductColumn column = ProductColumn.ofHeader(headers.get(index))
                    .orElseThrow(() -> refused(ErrorCodes.FIELD_CSV_COLUMN_UNKNOWN, position));
            if (columns.contains(column)) {
                throw refused(ErrorCodes.FIELD_CSV_COLUMN_TWICE, position);
            }
            columns.add(column);
        }
        if (!columns.contains(ProductColumn.ID) && !columns.contains(ProductColumn.NAME)) {
            throw refused(ErrorCodes.FIELD_CSV_COLUMN_MISSING, ProductColumn.ID.header(), ProductColumn.NAME.header());
        }
        return columns;
    }

    /** Spreadsheets may leave out empty cells at the end of a line, or add some. */
    private static Row row(CsvFormat.Line line, List<ProductColumn> columns) {
        List<String> cells = withoutTrailingBlanks(line.cells());
        if (cells.size() > columns.size()) {
            throw refused(ErrorCodes.FIELD_CSV_SURPLUS_CELL, line.number());
        }
        Map<ProductColumn, String> byColumn = new EnumMap<>(ProductColumn.class);
        for (int index = 0; index < columns.size(); index++) {
            byColumn.put(columns.get(index), index < cells.size() ? CsvFormat.restore(cells.get(index)) : "");
        }
        return new Row(line.number(), byColumn);
    }

    private static List<String> withoutTrailingBlanks(List<String> cells) {
        int size = cells.size();
        while (size > 0 && UniqueNames.isBlank(cells.get(size - 1))) {
            size--;
        }
        return cells.subList(0, size);
    }

    private static ValidationException refused(String code, Object... args) {
        return new ValidationException(new FieldViolation(FileService.FILE_FIELD, code, args));
    }
}
