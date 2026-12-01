package org.togglz.spring.proxy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.togglz.core.Feature;
import org.togglz.core.manager.FeatureManager;
import org.togglz.core.manager.FeatureManagerBuilder;
import org.togglz.core.repository.FeatureState;
import org.togglz.core.repository.mem.InMemoryStateRepository;
import org.togglz.core.user.NoOpUserProvider;
import org.togglz.core.util.NamedFeature;

import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link FeatureProxyFactoryBean}.
 *
 * @author Jakub Klebek
 */
class FeatureProxyFactoryBeanTest {

    @Test
    @DisplayName("doesn't support null feature")
    void doesntSupportNullFeature() {
        FeatureProxyFactoryBean bean = new FeatureProxyFactoryBean();
        Feature feature = null;
        bean.setFeature(feature);

        assertThrows(IllegalArgumentException.class, bean::afterPropertiesSet);
    }

    @Test
    @DisplayName("doesn't support feature with empty name")
    void doesntSupportFeatureWithEmptyName() {
        FeatureProxyFactoryBean bean = new FeatureProxyFactoryBean();
        Feature feature = new NamedFeature("");
        bean.setFeature(feature);

        assertThrows(IllegalArgumentException.class, bean::afterPropertiesSet);
    }

    @Test
    @DisplayName("uses the given feature manager instead of looking it up from the FeatureContext")
    @SuppressWarnings("unchecked")
    void usesGivenFeatureManager() {
        FeatureManager featureManager = new FeatureManagerBuilder()
                .featureEnum(Features.class)
                .stateRepository(new InMemoryStateRepository())
                .userProvider(new NoOpUserProvider())
                .build();
        Supplier<String> active = () -> "active";
        Supplier<String> inactive = () -> "inactive";

        FeatureProxyFactoryBean bean = new FeatureProxyFactoryBean();
        bean.setFeature(Features.F1);
        bean.setActive(active);
        bean.setInactive(inactive);
        bean.setProxyType(Supplier.class);
        bean.setFeatureManager(featureManager);
        bean.afterPropertiesSet();
        Supplier<String> proxy = (Supplier<String>) bean.getObject();

        featureManager.setFeatureState(new FeatureState(Features.F1, true));
        assertEquals("active", proxy.get());
        featureManager.setFeatureState(new FeatureState(Features.F1, false));
        assertEquals("inactive", proxy.get());
    }

    private enum Features implements Feature {
        F1
    }
}
