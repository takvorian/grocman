package de.tiktak.grocman.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.springframework.test.web.servlet.ResultMatcher;

/**
 * Assertions on JSON response bodies. {@code jsonPath("$.x").doesNotExist()} also accepts {@code "x": null}; API-C
 * requires the property to be absent, which only a look at the object's keys proves.
 */
public final class JsonAssertions {

    private JsonAssertions() {
    }

    /**
     * The object (or every object of a list) at {@code objectPath} exists and has no property {@code name}, not even
     * one with the value {@code null}.
     */
    public static ResultMatcher absent(String objectPath, String name) {
        return result -> {
            Object found = JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), objectPath);
            List<?> objects = found instanceof List<?> list ? list : List.of(found);
            assertThat(objects).as("objects at %s", objectPath).isNotEmpty()
                    .allSatisfy(object -> assertThat(object).as("%s at %s", name, objectPath).isInstanceOf(Map.class)
                            .asInstanceOf(InstanceOfAssertFactories.MAP)
                            .doesNotContainKey(name));
        };
    }
}
