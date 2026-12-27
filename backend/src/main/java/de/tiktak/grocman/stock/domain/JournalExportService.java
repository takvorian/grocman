package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.text.CsvFormat;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.setting.domain.SettingsService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Writes the journal as CSV file (FM-BK-18), in the format of the lists of the web UI (W00.6). */
@Service
public class JournalExportService {

    /** Most rows of one file, as for every list of the web UI. */
    public static final int MAX_ROWS = 10_000;
    /** How many rows are held as entities at a time. */
    private static final int CHUNK = 500;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss",
            Locale.ROOT);

    private final JournalService journal;
    private final MessageResolver messages;
    private final SettingsService settings;
    private final EntityManager entityManager;

    JournalExportService(JournalService journal, MessageResolver messages, SettingsService settings,
            EntityManager entityManager) {
        this.journal = journal;
        this.messages = messages;
        this.settings = settings;
        this.entityManager = entityManager;
    }

    /**
     * Every row of the filter. Their ids are read first, so that a booking made meanwhile neither repeats nor skips a
     * row; rows never change (FM-BK-2).
     *
     * @throws BusinessRuleException 422 {@code JOURNAL_EXPORT_TOO_LARGE} for more than {@value #MAX_ROWS} rows
     * @throws de.tiktak.grocman.common.error.ValidationException as for {@link JournalService#rows}
     */
    @Transactional(readOnly = true)
    public byte[] export(JournalFilter filter, Sort sort, Locale language) {
        List<Long> ids = journal.find(filter, sort, MAX_ROWS + 1);
        if (ids.size() > MAX_ROWS) {
            throw new BusinessRuleException(ErrorCodes.JOURNAL_EXPORT_TOO_LARGE, MAX_ROWS);
        }
        CsvFormat.Dialect dialect = CsvFormat.Dialect.of(language);
        List<List<String>> lines = new ArrayList<>();
        lines.add(Arrays.stream(JournalColumn.values())
                .map(column -> CsvFormat.neutralise(messages.resolve("server.stockJournal.column." + column.key(),
                        language))).toList());
        for (int start = 0; start < ids.size(); start += CHUNK) {
            journal.read(ids.subList(start, Math.min(start + CHUNK, ids.size())))
                    .forEach(row -> lines.add(line(row, dialect, language)));
            entityManager.clear();
        }
        return CsvFormat.write(dialect, lines);
    }

    private List<String> line(StockTransactionView row, CsvFormat.Dialect dialect, Locale language) {
        return Arrays.stream(JournalColumn.values()).map(column -> cell(column.of(row), dialect, language)).toList();
    }

    /** Numbers and dates are never neutralised: a spreadsheet shall read them as such. */
    private String cell(@Nullable Object value, CsvFormat.Dialect dialect, Locale language) {
        return switch (value) {
            case null -> "";
            case BigDecimal number -> number.stripTrailingZeros().toPlainString().replace('.', dialect.decimalMark());
            case Long number -> number.toString();
            case LocalDate date -> date.toString();
            case Instant time -> DATE_TIME.format(time.atZone(settings.timeZone()));
            case Enum<?> label -> CsvFormat.neutralise(messages.resolve("common.enum."
                    + label.getDeclaringClass().getSimpleName() + "." + label.name(), language));
            default -> CsvFormat.neutralise(value.toString());
        };
    }
}
