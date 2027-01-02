package org.togglz.spring.boot.actuate;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.assertj.AssertableWebApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.togglz.core.Feature;
import org.togglz.core.manager.FeatureManager;
import org.togglz.core.repository.FeatureState;
import org.togglz.core.repository.mem.InMemoryStateRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests for the <code>togglz.cache</code> properties.
 */
public class TogglzCacheTest extends BaseTest {

    @Test
    public void bulkRefreshIsDisabledByDefault() {
        contextRunnerWithFeatureProviderConfig()
            .withUserConfiguration(CountingStateRepositoryConfig.class)
            .withPropertyValues("togglz.cache.enabled: true", "togglz.cache.time-to-live: 200")
            .run(context -> assertEquals(0, bulkReadsAfterExpiry(context)));
    }

    @Test
    public void bulkRefreshCanBeEnabled() {
        contextRunnerWithFeatureProviderConfig()
            .withUserConfiguration(CountingStateRepositoryConfig.class)
            .withPropertyValues("togglz.cache.enabled: true", "togglz.cache.time-to-live: 200",
                    "togglz.cache.bulk-refresh-enabled: true")
            .run(context -> assertEquals(1, bulkReadsAfterExpiry(context)));
    }

    private static int bulkReadsAfterExpiry(AssertableWebApplicationContext context) throws InterruptedException {
        FeatureManager featureManager = context.getBean(FeatureManager.class);
        featureManager.getFeatureState(MyFeatures.FEATURE_ONE);
        featureManager.getFeatureState(MyFeatures.FEATURE_TWO);
        Thread.sleep(250);
        featureManager.getFeatureState(MyFeatures.FEATURE_ONE);
        return context.getBean(CountingStateRepository.class).bulkReads.get();
    }

    @Configuration
    protected static class CountingStateRepositoryConfig {

        @Bean
        public CountingStateRepository stateRepository() {
            return new CountingStateRepository();
        }
    }

    protected static class CountingStateRepository extends InMemoryStateRepository {

        private final AtomicInteger bulkReads = new AtomicInteger();

        @Override
        public Map<Feature, FeatureState> getFeatureStates(Collection<? extends Feature> features) {
            bulkReads.incrementAndGet();
            return super.getFeatureStates(features);
        }
    }
}
