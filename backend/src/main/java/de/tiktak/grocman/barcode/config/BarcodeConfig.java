package de.tiktak.grocman.barcode.config;

import de.tiktak.grocman.barcode.domain.BarcodeProvidersBootstrap;
import de.tiktak.grocman.barcode.domain.OpenFactsDatabase;
import de.tiktak.grocman.barcode.domain.OpenFactsProvider;
import de.tiktak.grocman.barcode.domain.ServiceRequests;
import de.tiktak.grocman.common.text.MessageResolver;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

/** The shipped services of the barcode lookup (FM-BC-5, D33), in the order they are asked at first. */
@Configuration(proxyBeanMethods = false)
public class BarcodeConfig {

    private static final int FOOD = 1;
    private static final int BEAUTY = 2;
    private static final int PRODUCTS = 3;
    private static final int PET_FOOD = 4;

    @Bean
    @Order(FOOD)
    OpenFactsProvider openFoodFacts(ServiceRequests requests, MessageResolver languages) {
        return new OpenFactsProvider(OpenFactsDatabase.FOOD, requests, languages);
    }

    @Bean
    @Order(BEAUTY)
    OpenFactsProvider openBeautyFacts(ServiceRequests requests, MessageResolver languages) {
        return new OpenFactsProvider(OpenFactsDatabase.BEAUTY, requests, languages);
    }

    @Bean
    @Order(PRODUCTS)
    OpenFactsProvider openProductsFacts(ServiceRequests requests, MessageResolver languages) {
        return new OpenFactsProvider(OpenFactsDatabase.PRODUCTS, requests, languages);
    }

    @Bean
    @Order(PET_FOOD)
    OpenFactsProvider openPetFoodFacts(ServiceRequests requests, MessageResolver languages) {
        return new OpenFactsProvider(OpenFactsDatabase.PET_FOOD, requests, languages);
    }

    /** After Liquibase and before requests are served. */
    @Bean
    SmartInitializingSingleton barcodeProvidersBootstrapAtStart(BarcodeProvidersBootstrap bootstrap) {
        return bootstrap::initialize;
    }
}
