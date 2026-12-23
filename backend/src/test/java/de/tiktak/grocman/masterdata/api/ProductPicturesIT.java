package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.file.domain.FileMetadata;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.file.domain.SampleFiles;
import de.tiktak.grocman.masterdata.domain.TestImages;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** FM-P-9: the picture of a product, scaled down to at most 1,024 px. */
@IntegrationTest
class ProductPicturesIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private FileService files;

    private MasterDataClient api;
    private ProductFixtures fixtures;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
    }

    private ResultActions upload(JsonNode product, long version, byte[] content, RequestPostProcessor user)
            throws Exception {
        return mvc.perform(multipart(HttpMethod.PUT, PRODUCTS + "/" + id(product) + "/picture")
                .file(new MockMultipartFile(FileService.FILE_FIELD, "photo", null, content))
                .param("version", Long.toString(version)).with(user));
    }

    @Test // FM-P-9: a photo becomes a JPEG of at most 1,024 px edge length, one with transparency a PNG
    void picture_isScaledDown() throws Exception {
        JsonNode product = fixtures.createProduct();

        JsonNode photo = api.expect(upload(product, 0, TestImages.jpeg(2048, 1024), WRITER), 200);
        assertThat(photo.get("version").asLong()).isEqualTo(1);
        long photoFile = photo.get("pictureFileId").asLong();
        BufferedImage stored = TestImages.read(mvc.perform(get("/api/v1/files/" + photoFile).with(READER))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
        assertThat(stored.getWidth()).isEqualTo(1024);
        assertThat(stored.getHeight()).isEqualTo(512);
        FileMetadata metadata = files.metadata(photoFile);
        assertThat(metadata.contentType()).isEqualTo("image/jpeg");
        assertThat(metadata.name()).isEqualTo("product-picture.jpg");

        JsonNode logo = api.expect(upload(product, 1, TestImages.transparentPng(100, 50), WRITER), 200);
        assertThat(files.metadata(logo.get("pictureFileId").asLong()).name()).isEqualTo("product-picture.png");
        assertThat(files.exists(photoFile)).isFalse();
    }

    @Test // FM-P-9: an edit keeps the picture; removing it or deleting the product deletes the file
    void pictureFiles_goWithTheProduct() throws Exception {
        JsonNode product = fixtures.createProduct();
        String path = PRODUCTS + "/" + id(product);
        long first = api.expect(upload(product, 0, TestImages.png(20, 20), WRITER), 200).get("pictureFileId").asLong();
        api.putJson(path, fixtures.update(product, "version", 1, "description", "Edited"), WRITER)
                .andExpect(jsonPath("$.pictureFileId").value(first));

        mvc.perform(delete(path + "/picture").param("version", "2").with(WRITER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pictureFileId").doesNotExist())
                .andExpect(jsonPath("$.version").value(3));
        assertThat(files.exists(first)).isFalse();

        long second = api.expect(upload(product, 3, TestImages.png(20, 20), WRITER), 200).get("pictureFileId")
                .asLong();
        api.deleteAs(path, 4, WRITER).andExpect(status().isNoContent());
        assertThat(files.exists(second)).isFalse();
    }

    @Test // FM-P-9, API-C-6: a picture is only removed by someone who has seen the product as it is
    void removal_checksTheVersion() throws Exception {
        JsonNode product = fixtures.createProduct();
        String path = PRODUCTS + "/" + id(product);
        long picture = api.expect(upload(product, 0, TestImages.png(20, 20), WRITER), 200).get("pictureFileId")
                .asLong();

        mvc.perform(delete(path + "/picture").param("version", "0").with(WRITER)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));

        api.getAs(path, READER).andExpect(jsonPath("$.pictureFileId").value(picture));
        assertThat(files.exists(picture)).isTrue();
    }

    @Test // FM-P-9, D30: the checks of the logos apply; version and permission are needed
    void unsuitablePicturesAndRequests_areRefused() throws Exception {
        JsonNode product = fixtures.createProduct();

        upload(product, 0, SampleFiles.SVG, WRITER).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_FILE_TYPE_NOT_ALLOWED));
        upload(product, 0, TestImages.pngClaiming(100_000, 100_000), WRITER).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_IMAGE_TOO_LARGE));
        upload(product, 7, TestImages.png(20, 20), WRITER).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        upload(product, 0, TestImages.png(20, 20), READER).andExpect(status().isForbidden());
        mvc.perform(delete(PRODUCTS + "/" + id(product) + "/picture").param("version", "0").with(READER))
                .andExpect(status().isForbidden());
        api.getAs(PRODUCTS + "/" + id(product), READER).andExpect(jsonPath("$.pictureFileId").doesNotExist());
    }
}
