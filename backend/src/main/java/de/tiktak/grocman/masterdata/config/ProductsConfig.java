package de.tiktak.grocman.masterdata.config;

import de.tiktak.grocman.masterdata.domain.PriceHistoryPeriod;
import de.tiktak.grocman.masterdata.domain.PriceSettings;
import de.tiktak.grocman.masterdata.domain.ProductSettings;
import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.RecordUseCounter;
import de.tiktak.grocman.masterdata.persistence.ProductBarcodeRepository;
import de.tiktak.grocman.masterdata.persistence.ProductPriceRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.ProductTransitionRepository;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wiring of the products: their settings (FM-SET, FM-P-1, FM-PR-6) and what they, their barcodes, transitions and prices
 * use of other master data (FM-P-8).
 */
@Configuration(proxyBeanMethods = false)
public class ProductsConfig {

    @Bean
    SettingDefinition<Long> defaultUnitSetting() {
        return ProductSettings.DEFAULT_UNIT;
    }

    @Bean
    SettingDefinition<Long> defaultLocationSetting() {
        return ProductSettings.DEFAULT_LOCATION;
    }

    @Bean
    RecordUseCounter productUnitUses(ProductRepository products) {
        return RecordUseCounter.of(RecordUse.UNIT_PRODUCTS, products::countByUnits);
    }

    @Bean
    RecordUseCounter productContainerTypeUses(ProductRepository products) {
        return RecordUseCounter.of(RecordUse.CONTAINER_TYPE_PRODUCTS, products::countByContainerTypes);
    }

    @Bean
    RecordUseCounter productGroupUses(ProductRepository products) {
        return RecordUseCounter.of(RecordUse.PRODUCT_GROUP_PRODUCTS, products::countByProductGroups);
    }

    @Bean
    RecordUseCounter productDefaultLocationUses(ProductRepository products) {
        return RecordUseCounter.of(RecordUse.LOCATION_DEFAULT_FOR_PRODUCTS, products::countByDefaultLocations);
    }

    @Bean
    RecordUseCounter productConsumeLocationUses(ProductRepository products) {
        return RecordUseCounter.of(RecordUse.LOCATION_CONSUME_FOR_PRODUCTS, products::countByConsumeLocations);
    }

    @Bean
    RecordUseCounter productStoreUses(ProductRepository products) {
        return RecordUseCounter.of(RecordUse.STORE_PRODUCTS, products::countByDefaultStores);
    }

    @Bean
    RecordUseCounter barcodeUnitUses(ProductBarcodeRepository barcodes) {
        return RecordUseCounter.of(RecordUse.UNIT_OTHER, barcodes::countByUnits);
    }

    @Bean
    RecordUseCounter barcodeStoreUses(ProductBarcodeRepository barcodes) {
        return RecordUseCounter.of(RecordUse.STORE_OTHER, barcodes::countByStores);
    }

    @Bean
    RecordUseCounter transitionActionUses(ProductTransitionRepository transitions) {
        return RecordUseCounter.of(RecordUse.ACTION_TRANSITIONS, transitions::countByActions);
    }

    @Bean
    RecordUseCounter transitionStateUses(ProductTransitionRepository transitions) {
        return RecordUseCounter.of(RecordUse.STATE_TRANSITIONS, transitions::countByStates);
    }

    @Bean
    RecordUseCounter transitionLocationUses(ProductTransitionRepository transitions) {
        return RecordUseCounter.of(RecordUse.LOCATION_OTHER, transitions::countByLocations);
    }

    @Bean
    RecordUseCounter productChildUses(ProductRepository products) {
        return RecordUseCounter.of(RecordUse.PRODUCT_CHILDREN, products::countByParents);
    }

    @Bean
    SettingDefinition<PriceHistoryPeriod> priceHistoryPeriodSetting() {
        return PriceSettings.HISTORY_PERIOD;
    }

    @Bean
    RecordUseCounter priceStoreUses(ProductPriceRepository prices) {
        return RecordUseCounter.of(RecordUse.STORE_OTHER, prices::countByStores);
    }

    @Bean
    RecordUseCounter priceUnitUses(ProductPriceRepository prices) {
        return RecordUseCounter.of(RecordUse.UNIT_OTHER, prices::countByUnits);
    }
}
