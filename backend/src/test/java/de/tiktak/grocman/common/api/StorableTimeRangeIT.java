package de.tiktak.grocman.common.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestItemController;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/**
 * API-C-1: dates and instants in requests are limited to the range every supported database stores unchanged
 * ({@code TimePrecision}: 1900-01-01 to 9999-12-31); the bounds survive a round trip through the database, values
 * beyond them are a field error, on every database alike.
 */
@IntegrationTest
@Import(TestItemController.class)
class StorableTimeRangeIT {

    private static final String ITEMS = "/api/v1/test-items";

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @BeforeEach
    void actAsSignedInUser() {
        mvc = TestUsers.mockMvc(context, TestUsers.withPermissions());
    }

    @ParameterizedTest
    @CsvSource({"1900-01-01", "1970-01-01", "9999-12-31"})
    void dateBounds_surviveTheRoundTrip(String date) throws Exception {
        roundTrip("bestBefore", date);
    }

    @ParameterizedTest
    @CsvSource({"1900-01-01T00:00:00Z", "1970-01-01T00:00:00Z", "9999-12-31T23:59:59.999999Z"})
    void instantBounds_surviveTheRoundTrip(String instant) throws Exception {
        roundTrip("happenedAt", instant);
    }

    private void roundTrip(String field, String value) throws Exception {
        String location = mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"%s","%s":"%s"}
                        """.formatted(UUID.randomUUID(), field, value)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        mvc.perform(get(location)).andExpect(jsonPath("$." + field).value(value));
    }

    @ParameterizedTest
    @CsvSource({
            "happenedAt, \"+10000-01-01T00:00:00Z\"",
            "happenedAt, \"+999999999-12-31T23:59:59Z\"",
            "happenedAt, \"0000-12-31T23:59:59.999999Z\"",
            "happenedAt, \"-0001-01-01T00:00:00Z\"",
            "happenedAt, \"1899-12-31T23:59:59.999999Z\""})
    void instantsBeyondTheBounds_areFieldErrors(String field, String json) throws Exception {
        expectInvalid(field, json);
    }

    @ParameterizedTest
    @CsvSource({"bestBefore, \"0000-12-31\"", "bestBefore, \"0001-01-01\"", "bestBefore, \"1899-12-31\""})
    void datesBeyondTheBounds_areFieldErrors(String field, String json) throws Exception {
        expectInvalid(field, json);
    }

    private void expectInvalid(String field, String json) throws Exception {
        mvc.perform(post(ITEMS).contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"%s","%s":%s}
                        """.formatted(UUID.randomUUID(), field, json)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
    }
}
