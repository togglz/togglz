package org.togglz.core.repository.cache;

import java.time.Clock;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import org.togglz.core.Feature;
import org.togglz.core.repository.FeatureState;
import org.togglz.core.repository.StateRepository;

/**
 * Simple implementation of {@link StateRepository} which adds caching capabilities to an existing repository. You should
 * consider using this class if lookups in your {@link StateRepository} are expensive (like database queries).
 *
 * <p>
 * If {@link #setBulkRefreshEnabled(boolean) bulk refresh} is enabled (it is disabled by default), when a cached entry
 * expires the states of all cached features are refreshed together with one call to
 * {@link StateRepository#getFeatureStates(java.util.Collection)}, so a repository that supports bulk reads (like
 * {@link org.togglz.core.repository.jdbc.JDBCStateRepository}) needs one lookup per TTL instead of one per feature. A feature
 * that isn't cached yet is loaded on its own.
 * </p>
 *
 * @author Christian Kaltepoth
 */
public class CachingStateRepository implements StateRepository {

    private final StateRepository delegate;

    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    private final long ttl;

    private final Map<Feature, Lock> locks = new ConcurrentHashMap<>();

    private final Object bulkReloadLock = new Object();

    // Guards generation and every write to the cache by a reload
    private final Object storeLock = new Object();

    // Incremented by every invalidation, so a reload that read the delegate before it doesn't store outdated states
    private volatile long generation;

    // After a failed bulk read, features are reloaded one at a time until this time, so a feature that fails to load
    // doesn't fail the others
    private volatile long bulkReadRetryTime;

    private volatile boolean bulkRefreshEnabled;

    private final ExecutorService executorService;

    //visible for tests
    static Clock clock = Clock.systemUTC();

    /**
     * Creates a caching facade for the supplied {@link StateRepository}. The cached state of a feature will only expire if
     * {@link #setFeatureState(FeatureState)} is invoked. You should therefore never use this constructor if the feature state
     * is modified directly (for example by modifying the database table or the properties file).
     *
     * @param delegate The repository to delegate invocations to
     */
    public CachingStateRepository(StateRepository delegate) {
        this(delegate, 0);
    }

    /**
     * Creates a caching facade for the supplied {@link StateRepository}. The cached state of a feature will expire after the
     * supplied TTL or if {@link #setFeatureState(FeatureState)} is invoked.
     *
     * @param delegate The repository to delegate invocations to
     * @param ttl      The time in milliseconds after which a cache entry will expire
     * @throws IllegalArgumentException if the specified ttl is negative
     */
    public CachingStateRepository(StateRepository delegate, long ttl) {
        this(delegate, ttl, (ExecutorService) null);
    }

    /**
     * Creates a caching facade for the supplied {@link StateRepository}. The cached state of a feature will expire after the
     * supplied TTL rounded down to milliseconds or if {@link #setFeatureState(FeatureState)} is invoked.
     *
     * @param delegate    The repository to delegate invocations to
     * @param ttl         The time in a given {@code ttlTimeUnit} after which a cache entry will expire
     * @param ttlTimeUnit The unit that {@code ttl} is expressed in
     */
    public CachingStateRepository(StateRepository delegate, long ttl, TimeUnit ttlTimeUnit) {
        this(delegate, ttlTimeUnit.toMillis(ttl));
    }

    /**
     * Creates a caching facade for the supplied {@link StateRepository}. The cached state of a feature will expire after the
     * supplied TTL rounded down to milliseconds or if {@link #setFeatureState(FeatureState)} is invoked.
     *
     * @param delegate        The repository to delegate invocations to
     * @param ttl             The time in milliseconds after which a cache entry will expire
     * @param executorService The thread pool for scheduling async refreshes of cache entries, if not provided entries would be reloaded synchronously, when
     *                        item is not in cache null will be returned
     * @throws IllegalArgumentException if the specified ttl is negative
     */
    public CachingStateRepository(StateRepository delegate, long ttl, ExecutorService executorService) {
        if (ttl < 0) {
            throw new IllegalArgumentException("Negative TTL value: " + ttl);
        }

        this.delegate = delegate;
        this.ttl = ttl;
        this.executorService = executorService;
    }

    /**
     * Creates a caching facade for the supplied {@link StateRepository}. The cached state of a feature will expire after the
     * supplied TTL rounded down to milliseconds or if {@link #setFeatureState(FeatureState)} is invoked.
     *
     * @param delegate        The repository to delegate invocations to
     * @param ttl             The time in a given {@code ttlTimeUnit} after which a cache entry will expire
     * @param ttlTimeUnit     The unit that {@code ttl} is expressed in
     * @param executorService The thread pool for scheduling async refreshes of cache entries, if not provided entries would be reloaded synchronously, when
     *                        item is not in cache null will be returned
     */
    public CachingStateRepository(StateRepository delegate, long ttl, TimeUnit ttlTimeUnit, ExecutorService executorService) {
        this(delegate, ttlTimeUnit.toMillis(ttl), executorService);
    }

    /**
     * Enables refreshing all expired cache entries with one {@link StateRepository#getFeatureStates(java.util.Collection)}
     * call to the delegate, instead of one {@link StateRepository#getFeatureState(Feature)} call per feature. Disabled by
     * default. Enable it only if the delegate reads many features efficiently in one call, as
     * {@link org.togglz.core.repository.jdbc.JDBCStateRepository} does.
     *
     * @param bulkRefreshEnabled {@code true} to refresh expired entries with one bulk read
     */
    public void setBulkRefreshEnabled(boolean bulkRefreshEnabled) {
        this.bulkRefreshEnabled = bulkRefreshEnabled;
    }

    @Override
    public FeatureState getFeatureState(Feature feature) {
        // first try to find it from the cache
        CacheEntry entry = cache.get(feature.name());
        if (asyncReload()) {
            if (entry == null || entry.isExpired()) {
                executorService.execute(() -> reloadFeatureState(feature));
            }
            return entry == null ? null : entry.getState();
        } else {
            if (isValidEntry(entry)) {
                return entry.getState();
            }
            // no cache hit
            return reloadFeatureState(feature);
        }
    }

    private boolean asyncReload() {
        return executorService != null;
    }

    private FeatureState reloadFeatureState(Feature feature) {
        locks.computeIfAbsent(feature, it -> new ReentrantLock())
             .lock();
        try {
            CacheEntry cachedState = cache.get(feature.name());
            if (isValidEntry(cachedState)) {
                return cachedState.getState();
            }
            return cachedState == null || !bulkRefreshEnabled ? loadFeatureState(feature) : reloadAllFeatureStates(feature);
        } finally {
            locks.get(feature).unlock();
        }
    }

    private FeatureState loadFeatureState(Feature feature) {
        long loadGeneration = generation;
        FeatureState featureState = delegate.getFeatureState(feature);
        synchronized (storeLock) {
            if (loadGeneration == generation) {
                storeFeatureState(feature, featureState);
            }
        }
        return featureState;
    }

    private FeatureState reloadAllFeatureStates(Feature feature) {
        synchronized (bulkReloadLock) {
            // another thread may have reloaded everything while this one waited
            CacheEntry cachedState = cache.get(feature.name());
            if (isValidEntry(cachedState)) {
                return cachedState.getState();
            }

            Map<String, Feature> features = new LinkedHashMap<>();
            for (CacheEntry entry : cache.values()) {
                features.put(entry.getFeature().name(), entry.getFeature());
            }
            features.put(feature.name(), feature);
            if (features.size() > 1 && clock.millis() >= bulkReadRetryTime) {
                try {
                    Map<Feature, FeatureState> featureStates = loadFeatureStates(features.values());
                    if (featureStates.containsKey(feature)) {
                        return featureStates.get(feature);
                    }
                } catch (RuntimeException e) {
                    bulkReadRetryTime = clock.millis() + ttl;
                }
            }
        }
        // outside the lock, so that single reads of different features don't wait for each other
        return loadFeatureState(feature);
    }

    private Map<Feature, FeatureState> loadFeatureStates(Collection<Feature> features) {
        long loadGeneration = generation;
        Map<Feature, FeatureState> featureStates = delegate.getFeatureStates(features);
        synchronized (storeLock) {
            if (loadGeneration == generation) {
                for (Feature feature : features) {
                    if (featureStates.containsKey(feature)) {
                        storeFeatureState(feature, featureStates.get(feature));
                    } else if (!asyncReload()) {
                        // not readable in bulk: the next lookup loads it on its own, which reports the error.
                        // Async lookups keep returning the cached state, as they do when a reload fails.
                        cache.remove(feature.name());
                    }
                }
            }
        }
        return featureStates;
    }

    private void storeFeatureState(Feature feature, FeatureState featureState) {
        cache.put(feature.name(), new CacheEntry(feature, featureState != null ? featureState.copy() : null, ttl));
    }

    private boolean isValidEntry(CacheEntry entry) {
        return entry != null && !entry.isExpired();
    }

    @Override
    public void setFeatureState(FeatureState featureState) {
        delegate.setFeatureState(featureState);
        synchronized (storeLock) {
            generation++;
            cache.remove(featureState.getFeature().name());
        }
    }

    /**
     * Clears the contents of the cache
     */
    public void clear() {
        synchronized (storeLock) {
            generation++;
            cache.clear();
        }
    }

    /**
     * This class represents a cached repository lookup
     */
    private static class CacheEntry {

        private final Feature feature;

        private final FeatureState state;

        private final long timestamp;

        private final long ttl;

        public CacheEntry(Feature feature, FeatureState state, final long ttl) {
            this.feature = feature;
            this.state = state;
            this.timestamp = clock.millis();
            this.ttl = ttl;
        }

        public Feature getFeature() {
            return feature;
        }

        public FeatureState getState() {
            return state;
        }

        public boolean isExpired() {
            if (ttl == 0) {
                return false;
            }
            return timestamp + ttl < clock.millis();
        }
    }

}
