package org.togglz.core.repository.jdbc;

import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcConnectionPool;
import org.junit.jupiter.api.Test;
import org.togglz.core.Feature;
import org.togglz.core.repository.FeatureState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class H2JDBCStateRepositoryTest extends JDBCStateRepositoryTest {

    @Override
    protected DataSource createDataSource() {
        return JdbcConnectionPool.create("jdbc:h2:mem:", "sa", "");
    }

    @Test
    void testShouldLeaveOutFeaturesWithoutStateIfTheDatabaseIgnoresCase() {

        dataSource = JdbcConnectionPool.create("jdbc:h2:mem:;IGNORECASE=TRUE", "sa", "");
        repository = createRepository(dataSource);
        update(dataSource, substitute("INSERT INTO %TABLE% VALUES ('f1', 1, NULL, NULL)"));
        update(dataSource, substitute("INSERT INTO %TABLE% VALUES ('F2', 1, NULL, NULL)"));

        Map<Feature, FeatureState> states = repository.getFeatureStates(List.of(TestFeature.F1, TestFeature.F2, TestFeature.F3));

        // the single read finds F1, so the bulk read must not report that it has no state
        assertTrue(repository.getFeatureState(TestFeature.F1).isEnabled());
        assertEquals(1, states.size());
        assertTrue(states.get(TestFeature.F2).isEnabled());
    }
}
