package org.togglz.core.repository;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.togglz.core.Feature;

/**
 * 
 * This interface defines the contract for a class that stores the feature state. Typical implementations are storing the state
 * in a persistent way that works even across application restarts.
 * 
 * @author Christian Kaltepoth
 * 
 */
public interface StateRepository {

    /**
     * Get the persisted state of a feature from the repository. If the repository doesn't contain any information regarding
     * this feature it must return <code>null</code>.
     * 
     * @param feature The feature to read the state for
     * @return The persisted feature state or <code>null</code>
     */
    FeatureState getFeatureState(Feature feature);

    /**
     * Get the persisted state of several features at once. Repositories that can read many features in one operation (like
     * a single database query) should override this method. The default implementation calls
     * {@link #getFeatureState(Feature)} for every feature.
     *
     * <p>
     * The returned map uses the supplied {@link Feature} instances as keys. A feature the repository has no information about
     * is mapped to <code>null</code>. A feature whose state could not be read (for example because its stored strategy
     * parameters are malformed) may be left out of the map, so that one broken feature doesn't fail the others. Callers
     * should read such a feature with {@link #getFeatureState(Feature)}, which reports the error.
     * </p>
     *
     * @param features The features to read the state for
     * @return A map from each feature to its persisted state or <code>null</code>
     */
    default Map<Feature, FeatureState> getFeatureStates(Collection<? extends Feature> features) {
        Map<Feature, FeatureState> states = new HashMap<>();
        for (Feature feature : features) {
            states.put(feature, getFeatureState(feature));
        }
        return states;
    }

    /**
     * Persist the supplied feature state. The repository implementation must ensure that subsequent calls to
     * {@link #getFeatureState(Feature)} return the same state as persisted using this method.
     * 
     * @param featureState The feature state to persist
     * @throws UnsupportedOperationException if this state repository does not support updates
     */
    void setFeatureState(FeatureState featureState);

}
