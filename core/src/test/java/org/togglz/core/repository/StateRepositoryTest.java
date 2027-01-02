package org.togglz.core.repository;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.togglz.core.Feature;
import org.togglz.core.repository.mem.InMemoryStateRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StateRepositoryTest {

    @Test
    void defaultBulkReadReturnsTheSingleReadOfEveryFeature() {

        InMemoryStateRepository repository = new InMemoryStateRepository();
        repository.setFeatureState(new FeatureState(TestFeature.F1, true));

        Map<Feature, FeatureState> states = repository.getFeatureStates(List.of(TestFeature.F1, TestFeature.F2));

        assertEquals(2, states.size());
        assertTrue(states.get(TestFeature.F1).isEnabled());
        assertSame(TestFeature.F1, states.get(TestFeature.F1).getFeature());
        assertTrue(states.containsKey(TestFeature.F2));
        assertNull(states.get(TestFeature.F2));
    }

    private enum TestFeature implements Feature {
        F1,
        F2
    }
}
