package de.tiktak.grocman.settings.api;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** API-SYS: system information and health check (Q-NF-4); API-C-12: Swagger UI and API description. */
@IntegrationTest
class SystemInfoIT {

    @Autowired
    private MockMvc mvc;

    @Test
    void systemInfo_reportsVersionDatabaseAndTime() throws Exception {
        mvc.perform(get("/api/v1/system/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(not("")))
                .andExpect(jsonPath("$.databaseProduct").value(expectedDatabaseProduct()))
                .andExpect(jsonPath("$.databaseVersion").value(not("")))
                .andExpect(jsonPath("$.serverTime").value(endsWith("Z")))
                .andExpect(jsonPath("$.defaultTimeZone").value("Europe/Berlin"));
    }

    /** L5: the product of the database this task runs against; a silent fallback to H2 fails. */
    private static String expectedDatabaseProduct() {
        return switch (System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, "h2")) {
            case "mariadb" -> "MariaDB";
            case "postgres" -> "PostgreSQL";
            default -> "H2";
        };
    }

    @Test
    void health_isUp() throws Exception { // Q-NF-4
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void apiDescriptionAndSwaggerUi_areServed() throws Exception { // API-C-12
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/system/info']").exists())
                // H5: record components are required unless @Nullable; objects carry their type
                .andExpect(jsonPath("$.components.schemas.Problem.type").value("object"))
                .andExpect(jsonPath("$.components.schemas.Problem.required").value(
                        containsInAnyOrder("type", "status", "detail", "instance", "code")))
                .andExpect(jsonPath("$.components.schemas.SystemInfoResponse.required.length()").value(5));
        mvc.perform(get("/swagger-ui"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("swagger-ui/index.html")));
    }
}
