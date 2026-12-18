package de.tiktak.grocman.common.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.http.converter.autoconfigure.ClientHttpMessageConvertersCustomizer;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * H-a: the lenient mapper for external JSON exists next to the strict API mapper without replacing it, and an outbound
 * client built the way Spring Boot builds it would use the strict one.
 */
@IntegrationTest
class ExternalJsonIT {

    private static final String EXTERNAL = "{\"n\":\"5\",\"unknown\":true}";
    private static final String URL = "https://api.example.org/product";

    record Sample(Integer n) {
    }

    @Autowired
    private ApplicationContext context;

    @Autowired
    private JsonMapper apiMapper;

    @Autowired
    private ExternalJson externalJson;

    @Autowired
    private ObjectProvider<ClientHttpMessageConvertersCustomizer> clientConverterCustomizers;

    @Test
    void apiMapper_staysTheOnlyJsonMapperBeanAndStaysStrict() {
        assertThat(context.getBeanNamesForType(JsonMapper.class)).hasSize(1);
        assertThatThrownBy(() -> apiMapper.readValue("{\"n\":\"5\"}", Sample.class))
                .isInstanceOf(JacksonException.class);
        assertThatThrownBy(() -> apiMapper.readValue("{\"n\":5,\"unknown\":true}", Sample.class))
                .isInstanceOf(JacksonException.class);
        assertThat(externalJson.read(EXTERNAL, Sample.class)).isEqualTo(new Sample(5));
    }

    @Test
    void clientWithBootsConverters_usesTheStrictApiMapper() {
        Consumer<HttpMessageConverters.ClientBuilder> bootConverters = converters ->
                clientConverterCustomizers.orderedStream().forEach(customizer -> customizer.customize(converters));
        RestClient.Builder builder = RestClient.builder().configureMessageConverters(bootConverters);

        assertThat(fetch(builder, "{\"n\":5}")).isEqualTo(new Sample(5));
        assertThatThrownBy(() -> fetch(builder, EXTERNAL)).isInstanceOf(RestClientException.class)
                .hasRootCauseInstanceOf(JacksonException.class);
    }

    @Test
    void plainSpringClient_usesItsOwnDefaultMapper() {
        assertThat(fetch(RestClient.builder(), EXTERNAL)).isEqualTo(new Sample(5));
    }

    private static Sample fetch(RestClient.Builder builder, String body) {
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        return builder.build().get().uri(URL).retrieve().body(Sample.class);
    }
}
