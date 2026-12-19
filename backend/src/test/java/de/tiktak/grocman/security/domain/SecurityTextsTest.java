package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Properties;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Q-I18N, Q-I18N-7, W24.3: every permission, permission area and kind and every shipped role has its label in English
 * and German.
 */
class SecurityTextsTest {

    @ParameterizedTest
    @ValueSource(strings = {"en", "de"})
    void everyPermissionAndRole_hasItsText(String language) throws IOException {
        Properties texts = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/i18n/security_" + language + ".properties")) {
            texts.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
        }

        Stream<String> keys = Stream.of(
                Arrays.stream(Permission.values()).map(permission -> "common.enum.Permission." + permission.name()),
                Arrays.stream(PermissionArea.values()).map(area -> "common.enum.PermissionArea." + area.name()),
                Arrays.stream(PermissionKind.values()).map(kind -> "common.enum.PermissionKind." + kind.name()),
                Arrays.stream(SystemRole.values()).map(SystemRole::textKey)).flatMap(stream -> stream);
        assertThat(keys).allSatisfy(key -> assertThat(texts.getProperty(key)).as(key).isNotBlank());
    }
}
