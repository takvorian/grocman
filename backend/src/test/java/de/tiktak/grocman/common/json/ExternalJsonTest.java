package de.tiktak.grocman.common.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** H-a: third-party JSON is read leniently, never with the strict API mapper. */
class ExternalJsonTest {

    private static final String EXTERNAL = "{\"n\":\"5\",\"unknown\":true}";
    private static final String URL = "https://api.example.org/product";

    record Sample(Integer n) {
    }

    private final ExternalJson externalJson = new ExternalJson();

    @Test
    void read_coercesNumbersFromStringsAndIgnoresUnknownProperties() {
        assertThat(externalJson.read(EXTERNAL, Sample.class)).isEqualTo(new Sample(5));
        assertThat(externalJson.mapper().readValue(EXTERNAL, Sample.class)).isEqualTo(new Sample(5));
    }

    @Test
    void restClientBuilder_readsResponsesLeniently() {
        RestClient.Builder builder = externalJson.restClientBuilder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(URL)).andRespond(withSuccess(EXTERNAL, MediaType.APPLICATION_JSON));

        assertThat(builder.build().get().uri(URL).retrieve().body(Sample.class)).isEqualTo(new Sample(5));
        server.verify();
    }
}
