package de.tiktak.grocman.notification.domain;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.NewUserAccount;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RoleService;
import de.tiktak.grocman.security.domain.SystemRole;
import de.tiktak.grocman.security.domain.UserAccountService;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.setting.domain.Setting;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Users with addresses, and the settings of the notifications changed through the API and restored afterwards. */
@TestComponent
public class NotificationTestData {

    public static final RequestPostProcessor ADMIN = TestUsers.withPermissions(Permission.SETTINGS_ADMIN);
    public static final String SMTP_USERNAME = "smtp-account-4711";
    public static final String SMTP_PASSWORD = "Smtp-S3cret-0815";
    /** An entry with this value is sent without the property {@code value}. */
    public static final Object NO_VALUE = new Object();
    private static final String SETTINGS = "/api/v1/settings";
    private static final String GROUP = "notifications.";

    private final MockMvc mvc;
    private final UserAccountService accounts;
    private final RoleService roles;
    private final UserAccountRepository users;
    private final SettingRepository rows;
    private final SettingsService settings;

    public NotificationTestData(MockMvc mvc, UserAccountService accounts, RoleService roles,
            UserAccountRepository users, SettingRepository rows, SettingsService settings) {
        this.mvc = mvc;
        this.accounts = accounts;
        this.roles = roles;
        this.users = users;
        this.rows = rows;
        this.settings = settings;
    }

    /** Deletes the rows of the group, so that the defaults apply again. */
    public void resetSettings() {
        List<Setting> changed = rows.findAll().stream()
                .filter(row -> row.getSettingKey().startsWith(GROUP)).toList();
        rows.deleteAll(changed);
        settings.loadAtStart();
    }

    public long createUser(String displayName, @Nullable String email, @Nullable String language) {
        return accounts.createUser(new NewUserAccount("mail-" + UUID.randomUUID(), displayName, email, language,
                Set.of(roles.systemRoleId(SystemRole.ADMINISTRATOR)), null, false));
    }

    public void deactivate(long userId) {
        var user = users.findWithPermissionsById(userId).orElseThrow();
        user.setActive(false);
        users.save(user);
    }

    /** Signed in as this user, with the permission to change settings. */
    public static RequestPostProcessor as(long userId, Permission... permissions) {
        return TestUsers.as(new AuthenticatedUser(userId, "mail-user", Set.of(permissions), false));
    }

    /** Names, values and versions as the settings page sends them. */
    public ResultActions change(Map<String, Object> values) throws Exception {
        return change(SETTINGS, ADMIN, values);
    }

    public ResultActions changeOwn(long userId, Map<String, Object> values) throws Exception {
        return change("/api/v1/me/settings", as(userId), values);
    }

    private ResultActions change(String path, RequestPostProcessor user, Map<String, Object> values)
            throws Exception {
        Map<String, JsonNode> current = read(path, user);
        List<Map<String, Object>> entries = new ArrayList<>();
        values.forEach((key, value) -> {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("key", key);
            if (value != NO_VALUE) {
                entry.put("value", value);
            }
            JsonNode version = current.get(key).get("version");
            entry.put("version", version == null ? null : version.asLong());
            entries.add(entry);
        });
        // the API's mapper leaves out null properties, but here null resets a setting
        JsonMapper withNulls = JsonMapper.builder().build();
        return mvc.perform(put(path).with(user).contentType(MediaType.APPLICATION_JSON)
                .content(withNulls.writeValueAsString(Map.of("settings", entries))));
    }

    /** The settings by key, as the API shows them. */
    public Map<String, JsonNode> read(String path, RequestPostProcessor user) throws Exception {
        return byKey(mvc.perform(get(path).with(user)).andReturn().getResponse().getContentAsString());
    }

    /** The settings of an answer by key. */
    public static Map<String, JsonNode> byKey(String answer) {
        Map<String, JsonNode> byKey = new LinkedHashMap<>();
        JsonMapper.shared().readTree(answer).forEach(entry -> byKey.put(entry.get("key").asString(), entry));
        return byKey;
    }

    /** Complete settings for a mail server on this machine without encryption. */
    public static Map<String, Object> mailServer(int port, boolean signIn) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("notifications.smtpHost", "127.0.0.1");
        values.put("notifications.smtpPort", port);
        values.put("notifications.smtpSecurity", "NONE");
        values.put("notifications.smtpUsername", signIn ? SMTP_USERNAME : "");
        values.put("notifications.smtpPassword", signIn ? SMTP_PASSWORD : null);
        values.put("notifications.senderAddress", "grocman@example.org");
        values.put("notifications.senderName", "Küche, GrocMan");
        return values;
    }
}
