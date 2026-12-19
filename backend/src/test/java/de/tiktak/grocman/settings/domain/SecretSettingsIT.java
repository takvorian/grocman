package de.tiktak.grocman.settings.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.settings.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSettings;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.Base64;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Q-SEC-9, W23.4: secret settings are stored encrypted, never returned and never logged; the API only says whether one
 * is stored. Proven with the test-only definition {@code test.apiKey} (no secret setting exists in M0).
 */
@IntegrationTest
@Import(TestSettings.class)
@ExtendWith(OutputCaptureExtension.class)
class SecretSettingsIT {

    private static final String SETTINGS = "/api/v1/settings";
    private static final String KEY = "test.apiKey";
    private static final String PLAINTEXT = "Plain-S3cret-Value-4711";
    private static final RequestPostProcessor ADMIN = TestUsers.withPermissions(Permission.SETTINGS_ADMIN);
    private static final String API_KEY_ENTRY = "$[?(@.key == 'test.apiKey')]";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SettingRepository repository;

    @Autowired
    private SettingsService settings;

    @Autowired
    private SecretCipher cipher;

    @BeforeEach
    @AfterEach
    void removeTheSecret() {
        repository.findByOwnerIdAndSettingKey(0L, KEY).ifPresent(repository::delete);
        settings.loadAtStart();
    }

    @Test // Q-SEC-9: stored encrypted, the response and the log only know that it is stored
    void secret_isStoredEncryptedAndNeverShown(CapturedOutput output) throws Exception {
        String body = putSecret("\"" + PLAINTEXT + "\"", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath(API_KEY_ENTRY + ".stored").value(contains(true)))
                .andExpect(jsonPath(API_KEY_ENTRY + ".secret").value(contains(true)))
                .andExpect(jsonPath(API_KEY_ENTRY + ".value").value(contains((Object) null)))
                .andExpect(jsonPath(API_KEY_ENTRY + ".defaultValue").value(contains((Object) null)))
                .andReturn().getResponse().getContentAsString();
        String listed = mvc.perform(get(SETTINGS).with(ADMIN)).andReturn().getResponse().getContentAsString();

        Setting row = repository.findByOwnerIdAndSettingKey(0L, KEY).orElseThrow();
        assertThat(row.getSettingValue()).startsWith(SecretCipher.FORMAT_V1).doesNotContain(PLAINTEXT);
        assertThat(row.toString()).doesNotContain(row.getSettingValue());
        assertThat(body).doesNotContain(PLAINTEXT).doesNotContain(row.getSettingValue());
        assertThat(listed).doesNotContain(PLAINTEXT);
        assertThat(output.getAll()).doesNotContain(PLAINTEXT).doesNotContain(row.getSettingValue());
        assertThat(settings.secret(TestSettings.SECRET)).contains(PLAINTEXT);
    }

    @Test // Q-SEC-9: the same value twice gives a different ciphertext
    void sameValueTwice_givesDifferentCiphertexts() throws Exception {
        putSecret("\"" + PLAINTEXT + "\"", null).andExpect(status().isOk());
        String first = repository.findByOwnerIdAndSettingKey(0L, KEY).orElseThrow().getSettingValue();

        putSecret("\"" + PLAINTEXT + "\"", 0L).andExpect(status().isOk());

        String second = repository.findByOwnerIdAndSettingKey(0L, KEY).orElseThrow().getSettingValue();
        assertThat(second).isNotEqualTo(first);
        assertThat(settings.secret(TestSettings.SECRET)).contains(PLAINTEXT);
    }

    @Test // Q-SEC-9, W23.4: an absent value leaves the secret unchanged, null deletes it
    void absentKeepsAndNullDeletes() throws Exception {
        putSecret("\"" + PLAINTEXT + "\"", null).andExpect(status().isOk());

        putEntry("{\"key\":\"" + KEY + "\",\"version\":0}, {\"key\":\"test.flag\",\"value\":false,\"version\":null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath(API_KEY_ENTRY + ".stored").value(contains(true)));
        assertThat(settings.secret(TestSettings.SECRET)).contains(PLAINTEXT);
        assertThat(repository.findByOwnerIdAndSettingKey(0L, KEY).orElseThrow().getVersion()).isZero();

        putSecret("null", 0L)
                .andExpect(status().isOk())
                .andExpect(jsonPath(API_KEY_ENTRY + ".stored").value(contains(false)));
        assertThat(settings.secret(TestSettings.SECRET)).isEmpty();
        assertThat(repository.findByOwnerIdAndSettingKey(0L, KEY)).get().extracting(Setting::getSettingValue).isNull();
        repository.findByOwnerIdAndSettingKey(0L, "test.flag").ifPresent(repository::delete);
    }

    @Test // Q-SEC-9: a secret is validated like text, and the error does not repeat it
    void invalidSecret_isAFieldErrorWithoutTheValue() throws Exception {
        String tooLong = "S".repeat(201);

        String body = putSecret("\"" + tooLong + "\"", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("settings[0].value"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(tooLong);
        putSecret("42", null).andExpect(status().isBadRequest());
    }

    @Test // Q-SEC-9: after a change of GROCMAN_SECRET_KEY the secret counts as not set, with one WARN without content
    void secretOfAnotherKey_countsAsNotSet(CapturedOutput output) throws Exception {
        SecretCipher otherKey = SecretCipher.forConfiguredKey("the-key-before-the-operator-changed-it", false);
        repository.save(Setting.global(KEY, otherKey.encrypt(PLAINTEXT, KEY)));

        settings.loadAtStart();

        assertNotStored();
        assertThat(output.getOut()).contains("Secret setting test.apiKey").doesNotContain(PLAINTEXT);
    }

    @Test // Q-SEC-9: an altered ciphertext counts as not set; it can be overwritten
    void tamperedSecret_countsAsNotSet() throws Exception {
        String stored = cipher.encrypt(PLAINTEXT, KEY);
        byte[] bytes = Base64.getDecoder().decode(stored.substring(SecretCipher.FORMAT_V1.length()));
        bytes[bytes.length / 2] ^= 0x20;
        Setting row = repository.save(Setting.global(KEY, SecretCipher.FORMAT_V1
                + Base64.getEncoder().encodeToString(bytes)));

        settings.loadAtStart();

        assertNotStored();
        putSecret("\"new-value\"", row.getVersion()).andExpect(status().isOk());
        assertThat(settings.secret(TestSettings.SECRET)).contains("new-value");
    }

    private void assertNotStored() throws Exception {
        mvc.perform(get(SETTINGS).with(ADMIN))
                .andExpect(jsonPath(API_KEY_ENTRY + ".stored").value(contains(false)));
        assertThat(settings.secret(TestSettings.SECRET)).isEmpty();
    }

    private ResultActions putSecret(String jsonValue, Long version) throws Exception {
        return putEntry("{\"key\":\"" + KEY + "\",\"value\":" + jsonValue + ",\"version\":" + version + "}");
    }

    private ResultActions putEntry(String entries) throws Exception {
        return mvc.perform(put(SETTINGS).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"settings\":[" + entries + "]}"));
    }
}
