package de.tiktak.grocman.setting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.security.domain.Permission;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-SET: how modules declare settings; the registry of all definitions. */
class SettingDefinitionTest {

    @Test
    void global_isForSettingsAdministratorsUnlessOpened() {
        SettingDefinition<Long> limit = SettingDefinition.global("stock.limit", SettingCodecs.integer(0, 9), 3L);

        assertThat(limit.scope()).isEqualTo(SettingScope.GLOBAL);
        assertThat(limit.writePermission()).isEqualTo(Permission.SETTINGS_ADMIN);
        assertThat(limit.isReadableByAll()).isFalse();
        assertThat(limit.isSecret()).isFalse();
        assertThat(limit.type()).isEqualTo(SettingType.INTEGER);
        assertThat(limit.defaultValue()).isEqualTo(3L);
        assertThat(limit.defaultCanonical()).isEqualTo("3");
        assertThat(limit.toString()).isEqualTo("SettingDefinition[stock.limit, INTEGER, GLOBAL]");

        SettingDefinition<Long> opened = limit.readableByAll().changeableWith(Permission.MASTERDATA_WRITE);
        assertThat(opened.isReadableByAll()).isTrue();
        assertThat(opened.writePermission()).isEqualTo(Permission.MASTERDATA_WRITE);
        assertThat(opened.key()).isEqualTo("stock.limit");
    }

    @Test
    void perUser_hasNoPermissionAndMayHaveNoDefault() {
        SettingDefinition<DayOfWeek> day = SettingDefinition.perUser("user.day",
                SettingCodecs.enumValue(DayOfWeek.class), null);

        assertThat(day.scope()).isEqualTo(SettingScope.USER);
        assertThat(day.writePermission()).isNull();
        assertThat(day.defaultValue()).isNull();
        assertThat(day.defaultCanonical()).isNull();
        assertThatThrownBy(day::readableByAll).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> day.changeableWith(Permission.STOCK_BOOK)).isInstanceOf(IllegalStateException.class);
    }

    @Test // Q-SEC-9
    void secret_isGlobalAdminOnlyAndNeverReadableByAll() {
        SettingDefinition<String> secret = SettingDefinition.secret("mail.password", 100);

        assertThat(secret.isSecret()).isTrue();
        assertThat(secret.type()).isEqualTo(SettingType.SECRET);
        assertThat(secret.scope()).isEqualTo(SettingScope.GLOBAL);
        assertThat(secret.defaultValue()).isNull();
        assertThatThrownBy(secret::readableByAll).isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"timeZone", "General.timeZone", "general.time-zone", "general.", ".zone", "a.b.c",
        "view.listColumns"})
    void key_mustBeGroupDotNameInCamelCaseOutsideTheViewGroup(String key) {
        assertThatThrownBy(() -> SettingDefinition.global(key, SettingCodecs.timeZone(), ZoneId.of("UTC")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void key_hasAMaximumLength() {
        String key = "g." + "a".repeat(SettingDefinition.KEY_MAX_LENGTH - 1);

        assertThatThrownBy(() -> SettingDefinition.global(key, SettingCodecs.bool(), true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void global_needsADefault() {
        assertThatThrownBy(() -> SettingDefinition.global("a.b", SettingCodecs.bool(), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test // a default may come from the environment
    void default_mustFitTheRules() {
        assertThatThrownBy(() -> SettingDefinition.global("a.b", SettingCodecs.integer(1, 9), 10L))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("a.b").hasMessageContaining("MAX");
    }

    @Test // Q-SEC-9: a secret names the settings that say where it is sent
    void sentTo_isForSecretsOnly() {
        SettingDefinition<Boolean> host = SettingDefinition.global("mail.host", SettingCodecs.bool(), true);

        assertThat(SettingDefinition.secret("mail.password", 9).destinationKeys()).isEmpty();
        assertThat(SettingDefinition.secret("mail.password", 9).sentTo(host).destinationKeys())
                .containsExactly("mail.host");
        assertThatThrownBy(() -> host.sentTo(host)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void registry_findsByKeyAndScopeInKeyOrder() {
        SettingRegistry registry = new SettingRegistry(List.of(GeneralSettings.WEEK_START, GeneralSettings.TIME_ZONE,
                GeneralSettings.USER_COLOR_SCHEME));

        assertThat(registry.find("general.timeZone")).containsSame(GeneralSettings.TIME_ZONE);
        assertThat(registry.find("general.unknown")).isEmpty();
        assertThat(registry.ofScope(SettingScope.GLOBAL)).containsExactly(GeneralSettings.TIME_ZONE,
                GeneralSettings.WEEK_START);
        assertThat(registry.ofScope(SettingScope.USER)).containsExactly(GeneralSettings.USER_COLOR_SCHEME);
    }

    @Test
    void registry_refusesTwoDefinitionsOfOneKey() {
        SettingDefinition<Boolean> twin = SettingDefinition.global("general.timeZone", SettingCodecs.bool(), true);

        assertThatThrownBy(() -> new SettingRegistry(List.of(GeneralSettings.TIME_ZONE, twin)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("general.timeZone");
    }

    @Test // Q-NF-5, W23.1: the module's own settings and their defaults
    void generalSettings_haveTheSpecifiedDefaults() {
        assertThat(GeneralSettings.TIME_ZONE.defaultCanonical()).isEqualTo("Europe/Berlin");
        assertThat(GeneralSettings.CURRENCY.defaultCanonical()).isEqualTo("EUR");
        // O11, FM-MP-1: the week starts on Saturday by default
        assertThat(GeneralSettings.WEEK_START.defaultCanonical()).isEqualTo("SATURDAY");
        assertThat(GeneralSettings.COLOR_SCHEME.defaultCanonical()).isEqualTo("SYSTEM");
        assertThat(List.of(GeneralSettings.TIME_ZONE, GeneralSettings.CURRENCY, GeneralSettings.WEEK_START,
                GeneralSettings.COLOR_SCHEME)).allMatch(SettingDefinition::isReadableByAll);
        assertThat(GeneralSettings.USER_COLOR_SCHEME.defaultValue()).isNull();
    }

    @Test // Q-SEC-9: a change never prints its value
    void settingChange_hidesItsValue() {
        assertThat(new SettingChange("test.apiKey", true, "S3cret-value", 4L).toString())
                .doesNotContain("S3cret-value").contains("test.apiKey");
        assertThat(new StoredSetting("test.apiKey", "v1:cipher", SettingScope.GLOBAL, null).toString())
                .doesNotContain("cipher");
    }
}
