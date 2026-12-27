package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.Unit;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** FM-U-5: the amount entered is shared among the entries it was taken from, without a rest. */
class PlannedWithdrawalTest {

    private final Unit unit = Mockito.mock(Unit.class);
    private final Unit otherUnit = Mockito.mock(Unit.class);
    private final StockEntry entry = Mockito.mock(StockEntry.class);

    private List<PlannedWithdrawal.Portion> portions(@Nullable String entered, String requested, String... taken) {
        List<StockChoice.Take> takes = new ArrayList<>();
        for (String amount : taken) {
            takes.add(new StockChoice.Take(entry, new BigDecimal(amount)));
        }
        return new PlannedWithdrawal(new PlannedWithdrawal.Asked("lines[0].", null, null, null, null,
                entered == null ? null : new BigDecimal(entered), entered == null ? null : unit),
                new BigDecimal(requested), new BigDecimal(requested), takes).portions();
    }

    /** As the rows record it. */
    private List<@Nullable String> entered(List<PlannedWithdrawal.Portion> portions) {
        return portions.stream().map(this::entered).toList();
    }

    private @Nullable String entered(PlannedWithdrawal.Portion portion) {
        Mockito.when(entry.getContent()).thenReturn(new EntryContent(new BigDecimal("99999999999"), null, null, null,
                null, null, null, false, null, null, null, null, null, null));
        EnteredAmount entered = ((EntryChange.Change) portion.toChange()).entered();
        return entered == null ? null : entered.amount().toPlainString();
    }

    private PlannedWithdrawal.Portion portion(String amount, @Nullable String entered, Unit enteredUnit) {
        return new PlannedWithdrawal.Portion(entry, new BigDecimal(amount),
                entered == null ? null : new EnteredAmount(new BigDecimal(entered), enteredUnit));
    }

    @Test // FM-U-5: a third each: the rounded shares are together exactly what was entered
    void shares_addUpToTheAmountEntered() {
        assertThat(entered(portions("1", "300", "100", "100", "100"))).containsExactly("0.3333", "0.3334", "0.3333");
    }

    @Test // FM-U-5: an entry that is not needed has no row; a share below the last decimal place is not recorded
    void portions_leaveOutWhatIsNotTaken() {
        assertThat(entered(portions("1", "1000", "0.01", "0", "999.99"))).containsExactly(null, "1.0000");
    }

    @Test // FM-BK-9: nobody entered an amount for a whole entry
    void wholeEntry_hasNoAmountEntered() {
        assertThat(entered(portions(null, "5", "5"))).containsExactly((String) null);
    }

    @Test // FM-BK-1, FM-U-5: one row per entry; amounts entered in different units have no sum
    void portionsOfOneEntry_addUp() {
        PlannedWithdrawal.Portion sum = portion("500", "0.5", unit).plus(portion("250", "0.25", unit));

        assertThat(sum.amount()).isEqualByComparingTo("750");
        assertThat(entered(sum)).isEqualTo("0.75");
        assertThat(entered(portion("1", "1", unit).plus(portion("1", "1", otherUnit)))).isNull();
        assertThat(entered(portion("1", null, unit).plus(portion("1", "1", unit)))).isNull();
        assertThat(entered(portion("1", "1", unit).plus(portion("1", null, unit)))).isNull();
        assertThat(entered(portion("1", "99999999999", unit).plus(portion("1", "1", unit)))).isNull();
    }

    @Test // FM-U-5: a share that rounds to 0 is no other unit: what another line adds to it is recorded
    void shareOfZero_keepsTheAmountOfTheOtherLine() {
        PlannedWithdrawal.Portion nothing = portion("0.04", "0.0000", unit);

        assertThat(entered(nothing.plus(portion("500", "0.5", unit)))).isEqualTo("0.5000");
        assertThat(entered(portion("500", "0.5", unit).plus(nothing))).isEqualTo("0.5000");
        assertThat(entered(nothing.plus(portion("1", "1", otherUnit)))).isNull();
        assertThat(entered(nothing)).isNull();
    }
}
