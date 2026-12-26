package de.tiktak.grocman.label.api;

import static de.tiktak.grocman.label.api.LabelTestClient.FORMATS;
import static de.tiktak.grocman.label.api.LabelTestClient.LABELS;
import static de.tiktak.grocman.label.api.LabelTestClient.READER;
import static de.tiktak.grocman.label.api.LabelTestClient.body;
import static de.tiktak.grocman.label.api.LabelTestClient.id;
import static de.tiktak.grocman.label.api.LabelTestClient.item;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

/** Prints and lists need the same few statements however many products and formats they show (FM-QR-4, W27). */
@IntegrationTest
class LabelStatementCountsIT {

    private static final int FEW = 2;
    private static final int MANY = 14;
    /** Format and products of a print; page and count of a list. */
    private static final int TWO_STATEMENTS = 2;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private TestUsers users;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private LabelTestClient api;
    private final List<Map<String, Object>> items = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        api = new LabelTestClient(mvc, json, units);
        for (int index = 0; index < MANY; index++) {
            items.add(item(api.product(), 1));
        }
    }

    private long statementsOf(Callable<MockHttpServletResponse> request) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            assertThat(request.call().getStatus()).isEqualTo(200);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test // FM-QR-4, W27.3
    void printAndPreview_needTwoStatements() throws Exception {
        long format = id(api.createFormat());
        for (String path : List.of(LABELS, LABELS + "?preview=true")) {
            for (int count : new int[] {FEW, MANY}) {
                Map<String, Object> request = body("formatId", format, "items", items.subList(0, count));
                assertThat(statementsOf(() -> api.post(path, request, READER))).as("%s, %s products", path, count)
                        .isEqualTo(TWO_STATEMENTS);
            }
        }
    }

    @Test // W27.5
    void formats_needTwoStatements() throws Exception {
        for (int index = 0; index <= MANY; index++) {
            api.createFormat();
        }
        for (int size : new int[] {FEW, MANY}) {
            assertThat(statementsOf(() -> api.get(FORMATS + "?size=" + size, READER))).as("%s formats", size)
                    .isEqualTo(TWO_STATEMENTS);
        }
    }

    @Test // W27.6: list and products, besides what the sign-in check of a real user reads
    void printList_needsTwoStatements() throws Exception {
        RequestPostProcessor user = users.loginWithPermissions(Permission.MASTERDATA_READ);
        long signIn = statementsOf(() -> api.get("/api/v1/label-formats/1", user)) - 1;

        for (int count : new int[] {FEW, MANY}) {
            api.delete(LABELS + "/print-list", user);
            api.expect(api.post(LABELS + "/print-list/entries", body("items", items.subList(0, count)), user), 200);
            assertThat(statementsOf(() -> api.get(LABELS + "/print-list", user)) - signIn).as("%s products", count)
                    .isEqualTo(TWO_STATEMENTS);
        }
    }
}
