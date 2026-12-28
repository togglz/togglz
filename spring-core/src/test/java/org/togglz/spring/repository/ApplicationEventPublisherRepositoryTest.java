/*
 * Copyright 2016 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.togglz.spring.repository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.togglz.core.Feature;
import org.togglz.core.repository.FeatureState;
import org.togglz.core.repository.StateRepository;
import org.togglz.core.repository.cache.CachingStateRepository;
import org.togglz.core.repository.mem.InMemoryStateRepository;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 *
 * Unit test for {@link ApplicationEventPublisherRepository}.
 *
 * @author Igor Khudoshin
 *
 */
class ApplicationEventPublisherRepositoryTest {

    @Mock
    private ApplicationEventPublisher mockApplicationEventPublisher;

    @Mock
    private ApplicationEvent mockEvent;

    private StateRepository delegate;

    @BeforeEach
    void setup() {
        MockitoAnnotations.initMocks(this);

        doNothing().when(mockApplicationEventPublisher).publishEvent(mockEvent);

        delegate = mock(StateRepository.class);
        // the mock supports the ENUM
        when(delegate.getFeatureState(DummyFeature.TEST))
            .thenReturn(new FeatureState(DummyFeature.TEST, true));
    }

    @AfterEach
    public void tearDown() {
        delegate = null;
    }

    @Test
    void saveFeatureStatePublishesEvent() {

        StateRepository repository = new ApplicationEventPublisherRepository(delegate, mockApplicationEventPublisher);

        FeatureState newFeatureState = new FeatureState(DummyFeature.TEST, false);
        repository.setFeatureState(newFeatureState);

        // delegate only called once
        verify(delegate).getFeatureState(DummyFeature.TEST);
        verify(delegate).setFeatureState(newFeatureState);
        verify(mockApplicationEventPublisher).publishEvent(any(FeatureStateChangedEvent.class));
        verifyNoMoreInteractions(delegate);

    }

    @Test
    void eventContainsPreviousStateWhenDelegateIsCached() {

        StateRepository cache = new CachingStateRepository(new InMemoryStateRepository());
        StateRepository repository = new ApplicationEventPublisherRepository(cache, mockApplicationEventPublisher);
        repository.setFeatureState(new FeatureState(DummyFeature.TEST, false));
        repository.getFeatureState(DummyFeature.TEST); // fill the cache
        clearInvocations(mockApplicationEventPublisher);

        FeatureState featureState = repository.getFeatureState(DummyFeature.TEST);
        repository.setFeatureState(featureState.setEnabled(true));

        ArgumentCaptor<FeatureStateChangedEvent> event = ArgumentCaptor.forClass(FeatureStateChangedEvent.class);
        verify(mockApplicationEventPublisher).publishEvent(event.capture());
        assertFalse(event.getValue().getPreviousFeatureState().isEnabled());
        assertTrue(event.getValue().getFeatureState().isEnabled());

    }

    private enum DummyFeature implements Feature {
        TEST
    }
}
