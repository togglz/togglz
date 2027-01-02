package org.togglz.core.repository.composite;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.togglz.core.Feature;
import org.togglz.core.repository.FeatureState;
import org.togglz.core.repository.StateRepository;
import org.togglz.core.repository.composite.CompositeStateRepository.IterationOrder;
import org.togglz.core.repository.composite.CompositeStateRepository.SetterSelection;
import org.togglz.core.repository.mem.InMemoryStateRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompositeStateRepositoryTest {

    private StateRepository repo1 = new InMemoryStateRepository();
    private StateRepository repo2 = new InMemoryStateRepository();
    private CompositeStateRepository crepo = new CompositeStateRepository(repo1, repo2);

    @BeforeEach
    void setup() {
        repo1 = new InMemoryStateRepository();
        repo2 = new InMemoryStateRepository();
        crepo = new CompositeStateRepository(repo1, repo2);
    }

    @Test
    void testFeatureNotFound() {
        assertNull(crepo.getFeatureState(TestFeature.F1));
    }

    @Test
    void testGetFeatureInFirstBackingRepo() {
        repo1.setFeatureState(new FeatureState(TestFeature.F1, true));

        assertTrue(crepo.getFeatureState(TestFeature.F1).isEnabled());
    }

    @Test
    void testGetFeatureInSecondBackingRepo() {
        repo2.setFeatureState(new FeatureState(TestFeature.F1, true));

        assertTrue(crepo.getFeatureState(TestFeature.F1).isEnabled());
    }

    @Test
    void testGetFeatureFIFO() {
        repo1.setFeatureState(new FeatureState(TestFeature.F1, false));
        repo2.setFeatureState(new FeatureState(TestFeature.F1, true));

        assertFalse(crepo.getFeatureState(TestFeature.F1).isEnabled());
    }

    @Test
    void testGetFeatureLIFO() {
        repo1.setFeatureState(new FeatureState(TestFeature.F1, false));
        repo2.setFeatureState(new FeatureState(TestFeature.F1, true));
        crepo.setIterationOrder(IterationOrder.LIFO);

        assertTrue(crepo.getFeatureState(TestFeature.F1).isEnabled());
    }

    @Test
    void testSetFeatureLAST() {
        crepo.setFeatureState(new FeatureState(TestFeature.F1, true));

        assertNull(repo1.getFeatureState(TestFeature.F1));
        assertTrue(repo2.getFeatureState(TestFeature.F1).isEnabled());
    }

    @Test
    void testSetFeatureFIRST() {
        crepo.setSetterSelection(SetterSelection.FIRST);
        crepo.setFeatureState(new FeatureState(TestFeature.F1, true));

        assertTrue(repo1.getFeatureState(TestFeature.F1).isEnabled());
        assertNull(repo2.getFeatureState(TestFeature.F1));
    }

    @Test
    void testBulkReadAsksEachRepositoryOnlyForUnresolvedFeatures() {
        repo1 = Mockito.spy(new InMemoryStateRepository());
        repo2 = Mockito.spy(new InMemoryStateRepository());
        crepo = new CompositeStateRepository(repo1, repo2);
        repo1.setFeatureState(new FeatureState(TestFeature.F1, false));
        repo2.setFeatureState(new FeatureState(TestFeature.F1, true));
        repo2.setFeatureState(new FeatureState(TestFeature.F2, true));

        Map<Feature, FeatureState> states = crepo.getFeatureStates(List.of(TestFeature.F1, TestFeature.F2, TestFeature.F3));

        assertEquals(3, states.size());
        assertFalse(states.get(TestFeature.F1).isEnabled());
        assertTrue(states.get(TestFeature.F2).isEnabled());
        assertTrue(states.containsKey(TestFeature.F3));
        assertNull(states.get(TestFeature.F3));
        Mockito.verify(repo1).getFeatureStates(List.of(TestFeature.F1, TestFeature.F2, TestFeature.F3));
        Mockito.verify(repo2).getFeatureStates(List.of(TestFeature.F2, TestFeature.F3));
    }

    @Test
    void testBulkReadLIFO() {
        repo1.setFeatureState(new FeatureState(TestFeature.F1, false));
        repo2.setFeatureState(new FeatureState(TestFeature.F1, true));
        crepo.setIterationOrder(IterationOrder.LIFO);

        assertTrue(crepo.getFeatureStates(List.of(TestFeature.F1)).get(TestFeature.F1).isEnabled());
    }

    @Test
    void testBulkReadMatchesSingleReads() {
        repo1.setFeatureState(new FeatureState(TestFeature.F1, false));
        repo2.setFeatureState(new FeatureState(TestFeature.F2, true).setStrategyId("s"));

        Map<Feature, FeatureState> states = crepo.getFeatureStates(List.of(TestFeature.values()));

        for (TestFeature feature : TestFeature.values()) {
            FeatureState single = crepo.getFeatureState(feature);
            FeatureState bulk = states.get(feature);
            assertEquals(single == null, bulk == null);
            if (single != null) {
                assertEquals(single.isEnabled(), bulk.isEnabled());
                assertEquals(single.getStrategyId(), bulk.getStrategyId());
            }
        }
    }

    @Test
    void testFeatureLeftOutOfABulkReadIsLeftOutWithoutFailingTheOthers() {
        repo1 = Mockito.spy(new InMemoryStateRepository());
        crepo = new CompositeStateRepository(repo1, repo2);
        repo2.setFeatureState(new FeatureState(TestFeature.F1, true));
        repo2.setFeatureState(new FeatureState(TestFeature.F2, true));
        Map<Feature, FeatureState> partial = new HashMap<>();
        partial.put(TestFeature.F2, null);
        Mockito.doReturn(partial).when(repo1).getFeatureStates(Mockito.anyCollection());
        Mockito.doThrow(new IllegalStateException("broken")).when(repo1).getFeatureState(TestFeature.F1);

        Map<Feature, FeatureState> states = crepo.getFeatureStates(List.of(TestFeature.F1, TestFeature.F2));

        assertFalse(states.containsKey(TestFeature.F1));
        assertTrue(states.get(TestFeature.F2).isEnabled());
        assertThrows(IllegalStateException.class, () -> crepo.getFeatureState(TestFeature.F1));
    }

    enum TestFeature implements Feature {
        F1,
        F2,
        F3
    }
}
