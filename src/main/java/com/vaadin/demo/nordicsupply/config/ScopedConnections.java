package com.vaadin.demo.nordicsupply.config;

import java.util.Map;
import java.util.stream.Collectors;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.vaadin.demo.nordicsupply.session.Scope;
import com.vaadin.demo.nordicsupply.session.Scopes;

/**
 * Provides the database connections on which the model's queries run. There is one read-only database account per
 * region, and one per country for the Dashboard country filter. Each account can read only its own schema of filtered
 * views. {@code DataConfig} creates these schemas at start-up. It runs {@code db/scoped-views.sql} once per scope and
 * writes the scope's countries into the views.
 * <p>
 * A query therefore returns only rows of the countries of the selected demo user, or of the one country that the user
 * selected in the filter. The database enforces this. It does not depend on the prompt or on the SQL that the model
 * writes.
 * <p>
 * One account per scope works for the country filter only because the filter has few, fixed values and every country
 * is part of a region. It is not a general pattern for filtering. A date range or a second filter needs views that
 * read a value which the application sets before each query, or in PostgreSQL a policy that reads
 * {@code current_setting()}. H2 cannot cache a view that reads such a value (see {@code db/scoped-views.sql}). A query
 * can also change the value. Use such a value only to narrow what a user chose to see. What a user is allowed to see
 * must depend on the account or role.
 * <p>
 * The accounts exist only to give the database a user to filter by. The demo's users switch between them freely, and
 * the password is the one in the script. A deployment with a real database creates the accounts itself and keeps
 * their credentials with its other secrets, outside the repository.
 */
@Service
public class ScopedConnections {

    /**
     * Timeout for a query that the model wrote. The row limit in {@code JdbcQueryExecutor} limits the size of a
     * result. It does not limit the memory that a sort over a very large join needs while the query runs, so the
     * timeout must be short too.
     */
    private static final int AI_QUERY_TIMEOUT_SECONDS = 30;

    private static final String SCHEMA_PREFIX = "scoped_";

    private static final String USER_PREFIX = "ai_reader_";

    /** The password that the script sets for every reader account. */
    private static final String PASSWORD = "reader";

    private static final int POOL_SIZE = 4;

    /**
     * Words that H2 treats as keywords and that a model often writes as column aliases. The examples of the chart
     * controller use the alias {@code value} for the numeric column, and period columns are often named {@code year}
     * or {@code month}. On these connections the words are normal identifiers, so such a query does not fail with a
     * syntax error.
     */
    private static final String NON_KEYWORDS = "VALUE,YEAR,MONTH,DAY,HOUR,MINUTE,SECOND,KEY";

    /** One connection pool per scope, by the scope's key. A pool opens its first connection when a query needs it. */
    private final Map<String, HikariDataSource> pools =
            Scopes.all().stream().collect(Collectors.toMap(Scope::key, ScopedConnections::pool));

    /** Returns the name of the schema with a scope's views: {@code scoped_} followed by the scope's key. */
    static String schemaFor(Scope scope) {
        return SCHEMA_PREFIX + scope.key();
    }

    /** Returns the name of the account that reads a scope's schema: {@code ai_reader_} followed by the scope's key. */
    static String userFor(Scope scope) {
        return USER_PREFIX + scope.key();
    }

    /**
     * Returns a {@link JdbcTemplate} for the connection pool of a region or of one country. A query on it reads only
     * rows of the countries of that scope. The template has the timeout for queries that the model wrote.
     *
     * @throws IllegalArgumentException when the scope is not one of the four regions or the six countries
     */
    public JdbcTemplate templateFor(Scope scope) {
        var pool = pools.get(scope.key());
        if (pool == null) {
            throw new IllegalArgumentException("not a region or a country of the demo: " + scope.key());
        }
        var template = new JdbcTemplate(pool);
        template.setQueryTimeout(AI_QUERY_TIMEOUT_SECONDS);
        return template;
    }

    @PreDestroy
    void closePools() {
        pools.values().forEach(HikariDataSource::close);
    }

    /**
     * Creates the connection pool of a scope. The JDBC URL selects the scope's schema and sets {@link #NON_KEYWORDS}.
     * It does not set {@code DB_CLOSE_DELAY} like the application's connection, because only an administrator can
     * set that option.
     */
    private static HikariDataSource pool(Scope scope) {
        var ds = new HikariDataSource();
        ds.setJdbcUrl(DataConfig.DATABASE + ";SCHEMA=" + schemaFor(scope) + ";NON_KEYWORDS=" + NON_KEYWORDS);
        ds.setUsername(userFor(scope));
        ds.setPassword(PASSWORD);
        ds.setPoolName(userFor(scope));
        ds.setMaximumPoolSize(POOL_SIZE);
        return ds;
    }
}
