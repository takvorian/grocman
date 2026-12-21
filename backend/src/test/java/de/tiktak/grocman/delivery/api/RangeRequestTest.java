package de.tiktak.grocman.delivery.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.delivery.api.RangeRequest.Answer;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;

/** W01.1 (recheck 2, RFC 9110 14.2, 13.1.5): what a range request for a file of 10 bytes gets. */
class RangeRequestTest {

    private static final String TAG = "\"abc-a\"";
    /** Sat, 19 Dec 2026 10:00:00 GMT plus some milliseconds, which HTTP dates do not carry. */
    private static final long LAST_MODIFIED = 1_797_674_400_123L;
    private static final Resource FILE = new ByteArrayResource("0123456789".getBytes(StandardCharsets.US_ASCII));

    @ParameterizedTest(name = "{0} / If-Range {1} -> {2}")
    @CsvSource(nullValues = "none", delimiter = '|', value = {
        "none | none | WHOLE_FILE",
        "bytes=0-4 | none | PARTS",
        "bytes=-3 | none | PARTS",
        "bytes=2- | none | PARTS",
        "bytes= 0-1 , 4-5 | none | PARTS",
        "bytes=10- | none | UNSATISFIABLE",
        "bytes=0-1,2-3,4-5,0-9 | none | UNSATISFIABLE",
        "bytes=99999999999999999999- | none | UNSATISFIABLE",
        "items=0-1 | none | IGNORED_RANGE",
        "Bytes=0-1 | none | IGNORED_RANGE",
        "bytes=x-y | none | IGNORED_RANGE",
        "bytes=5-1 | none | IGNORED_RANGE",
        "bytes=99999999999999999999-1 | none | IGNORED_RANGE",
        "bytes=- | none | IGNORED_RANGE",
        "bytes=0-1, | none | IGNORED_RANGE",
        "bytes=0-4 | \"abc-a\" | PARTS",
        "bytes=0-4 | W/\"abc-a\" | IGNORED_RANGE",
        "bytes=0-4 | \"other\" | IGNORED_RANGE",
        "bytes=0-4 | Sat, 19 Dec 2026 10:00:00 GMT | PARTS",
        "bytes=0-4 | Sat, 19 Dec 2026 10:00:01 GMT | IGNORED_RANGE",
        "bytes=0-4 | not a date | IGNORED_RANGE",
        "bytes=10- | \"other\" | IGNORED_RANGE"})
    void answer(String range, String ifRange, Answer expected) {
        assertThat(RangeRequest.answer(range, ifRange, TAG, LAST_MODIFIED, FILE)).isEqualTo(expected);
    }
}
