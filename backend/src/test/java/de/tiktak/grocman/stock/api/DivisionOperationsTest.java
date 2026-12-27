package de.tiktak.grocman.stock.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import de.tiktak.grocman.stock.domain.BookingRequests;
import de.tiktak.grocman.stock.domain.MergeService;
import de.tiktak.grocman.stock.domain.OpeningService;
import de.tiktak.grocman.stock.domain.SplitService;
import de.tiktak.grocman.stock.domain.StateChangeService;
import de.tiktak.grocman.stock.domain.TransferService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** What opening, transfer, split, merge and state change call themselves towards {@link BookingRequests} (FM-BK-6). */
class DivisionOperationsTest {

    private static final String KEY = "key";

    private final BookingRequests requests = mock();
    private final BookingSources sources = mock();
    private final DivisionMapper mapper = mock();

    @Test // FM-BK-6: names of their own, or a key used at one of them could repeat the answer of another
    void operations_haveDifferentNames() {
        new OpeningController(mock(OpeningService.class), requests, sources, mapper).book(null, false, KEY, null);
        new TransferController(mock(TransferService.class), requests, sources, mapper).book(null, false, KEY, null);
        new SplitController(mock(SplitService.class), requests, sources, mapper).book(null, false, KEY, null);

        new MergeController(mock(MergeService.class), requests, sources, mock(MergeMapper.class)).book(null, false,
                KEY, null);
        new StateChangeController(mock(StateChangeService.class), requests, sources, mock(StateChangeMapper.class))
                .book(null, false, KEY, null);

        ArgumentCaptor<String> operations = ArgumentCaptor.captor();
        verify(requests, times(5)).once(any(), operations.capture(), any(), any());
        assertThat(operations.getAllValues()).isEqualTo(List.of("/api/v1/stock/openings", "/api/v1/stock/transfers",
                "/api/v1/stock/splits", "/api/v1/stock/merges", "/api/v1/stock/state-changes"));
    }
}
