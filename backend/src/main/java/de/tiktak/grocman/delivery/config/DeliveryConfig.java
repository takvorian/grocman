package de.tiktak.grocman.delivery.config;

import de.tiktak.grocman.delivery.domain.DeliverySettings;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Wiring of the delivery module (E3): web UI and APK download; the rules are in {@code delivery.domain}. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(DeliverySettings.class)
public class DeliveryConfig {
}
