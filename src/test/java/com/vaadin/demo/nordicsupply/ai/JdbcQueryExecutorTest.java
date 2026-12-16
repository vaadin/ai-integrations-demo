package com.vaadin.demo.nordicsupply.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;

import com.vaadin.flow.component.ai.provider.ToolException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

import com.vaadin.demo.nordicsupply.config.PackData;

class JdbcQueryExecutorTest {

    private static EmbeddedDatabase db;
    private static JdbcTemplate jdbc;
    private static JdbcQueryExecutor executor;

    @BeforeAll
    static void createTestDatabase() {
        db = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("providertest")
                .build();
        jdbc = new JdbcTemplate(db);
        jdbc.execute("CREATE TABLE widgets (id INT PRIMARY KEY, name VARCHAR(20))");
        jdbc.update("INSERT INTO widgets (id, name) VALUES (1, 'one'), (2, 'two')");
        jdbc.execute("CREATE TABLE numbers AS SELECT x FROM SYSTEM_RANGE(1, 1000)");
        jdbc.execute("CREATE TABLE people (name VARCHAR(40))");
        jdbc.update("INSERT INTO people (name) VALUES ('Kairagear Oy')");
        executor = new JdbcQueryExecutor(() -> jdbc, new PackData());
    }

    @AfterAll
    static void shutDownTestDatabase() {
        db.shutdown();
    }

    @Test
    void returnsSchemaTextOfDataset() throws Exception {
        assertThat(executor.getSchema())
                .startsWith("You are querying the order-desk database of Nordic Supply")
                .isEqualTo(new PackData().read("sql/ai-schema-h2.txt"));
    }

    @Test
    void rejectsResultOverRowLimitAndReturnsResultAtLimit() {
        assertThatThrownBy(() -> executor.executeQuery("SELECT a.x FROM numbers a, numbers b"))
                .isInstanceOf(ToolException.class)
                .hasMessage("The query returns more than 10000 rows; aggregate or narrow it.");
        assertThat(executor.executeQuery("SELECT a.x FROM numbers a, numbers b LIMIT 10000"))
                .hasSize(10_000);
    }

    /**
     * Both kinds of query can use all heap memory before the timeout or the row limit stops them, and H2 then closes
     * the whole database. The check ignores the case of the keyword. It allows a number with eight digits, and it
     * allows the keyword and a long number inside a string literal.
     */
    @Test
    void rejectsRecursiveQueryAndHugeNumber() {
        for (var query : List.of(
                "WITH RECURSIVE t(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM t WHERE n < 100000000)"
                        + " SELECT MAX(n) FROM t",
                "with recursive t(n) as (select 1 union all select n + 1 from t where n < 10) select max(n) from t")) {
            assertThatThrownBy(() -> executor.executeQuery(query))
                    .as(query)
                    .isInstanceOf(ToolException.class)
                    .hasMessage("Recursive queries are not available on this connection.");
        }
        for (var digits : List.of("2147483647", "100000000")) {
            assertThatThrownBy(() -> executor.executeQuery(
                            "SELECT LPAD(name, " + digits + ", 'x') FROM widgets WHERE name = 'one'"))
                    .as(digits)
                    .isInstanceOf(ToolException.class)
                    .hasMessage("A number of nine or more digits is not needed here; use a smaller literal.");
        }
        assertThat(executor.executeQuery("SELECT LPAD(name, 10000000, 'x') FROM widgets WHERE name = 'one'"))
                .hasSize(1);
        assertThat(executor.executeQuery("SELECT name FROM widgets WHERE name <> 'recursive 1234567890'"))
                .hasSize(2);
    }

    /**
     * The query would produce a billion rows, which takes much longer than the one-second timeout of this connection.
     * The error is the row limit and not the timeout. This shows that the database stopped at the row limit and did
     * not build the whole result.
     */
    @Test
    void databaseStopsAtRowLimit() {
        var impatient = new JdbcTemplate(db);
        impatient.setQueryTimeout(1);
        var capped = new JdbcQueryExecutor(() -> impatient, new PackData());

        assertThatThrownBy(() -> capped.executeQuery("SELECT a.x, b.x, c.x FROM numbers a, numbers b, numbers c"))
                .isInstanceOf(ToolException.class)
                .hasMessage("The query returns more than 10000 rows; aggregate or narrow it.");
    }

    /**
     * The database's clock is the system clock and not the demo's date. The schema text may mention
     * {@code CURRENT_DATE} and {@code CURRENT_TIMESTAMP} only to forbid them.
     */
    @Test
    void schemaTextForbidsDatabaseClock() {
        assertThat(executor.getSchema().lines().filter(line -> line.contains("CURRENT_")))
                .isNotEmpty()
                .allMatch(line -> line.contains("Never CURRENT_DATE or CURRENT_TIMESTAMP"));
    }

    @Test
    void returnsRowsAsColumnMaps() {
        assertThat(executor.executeQuery("SELECT id, name FROM widgets ORDER BY id"))
                .containsExactly(Map.of("ID", 1, "NAME", "one"), Map.of("ID", 2, "NAME", "two"));
    }

    @Test
    void allowsCommonTableExpressionAndTrailingSemicolons() {
        assertThat(executor.executeQuery("WITH t AS (SELECT 1 AS n) SELECT n FROM t"))
                .hasSize(1);
        assertThat(executor.executeQuery("  select name from widgets;; ")).hasSize(2);
    }

    @Test
    void rejectsNonSelectStatementWithoutRunningIt() {
        assertThatThrownBy(() -> executor.executeQuery("DELETE FROM widgets"))
                .isInstanceOf(ToolException.class)
                .hasMessage("Only SELECT statements are allowed on this connection.");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM widgets", Integer.class))
                .isEqualTo(2);
    }

    @Test
    void rejectsFileFunctions() {
        assertThatThrownBy(() -> executor.executeQuery("SELECT * FROM CSVREAD('x.csv')"))
                .isInstanceOf(ToolException.class)
                .hasMessage("The function CSVREAD is not available on this connection.");
        assertThatThrownBy(() -> executor.executeQuery("SELECT file_read ('x') FROM widgets"))
                .isInstanceOf(ToolException.class)
                .hasMessage("The function FILE_READ is not available on this connection.");
    }

    /** H2 lets every account read the whole catalogue. The error text tells the model to use the schema text. */
    @Test
    void rejectsCatalogueQueryInAnyNotation() {
        for (var query : List.of(
                "SELECT table_name FROM information_schema.tables",
                "SELECT table_name FROM \"INFORMATION_SCHEMA\".\"TABLES\"",
                "SELECT * FROM Information_Schema.columns /* the catalogue */")) {
            assertThatThrownBy(() -> executor.executeQuery(query))
                    .as(query)
                    .isInstanceOf(ToolException.class)
                    .hasMessage("The catalogue is not available on this connection; the schema text lists the tables"
                            + " and their columns.");
        }
        assertThat(executor.executeQuery("SELECT name FROM widgets WHERE name <> 'information_schema'"))
                .hasSize(2);
    }

    /** {@code DISK_SPACE_USED} returns information about a table that the account cannot read. */
    @Test
    void rejectsFunctionThatDescribesTable() {
        assertThatThrownBy(() -> executor.executeQuery("SELECT DISK_SPACE_USED('PUBLIC.USERS')"))
                .isInstanceOf(ToolException.class)
                .hasMessage("The function DISK_SPACE_USED is not available on this connection.");
    }

    /** The error text is the same as for a table that the account has no rights for. */
    @Test
    void reportsMissingTableAsUnavailable() {
        assertThatThrownBy(() -> executor.executeQuery("SELECT * FROM gadgets"))
                .isInstanceOf(ToolException.class)
                .hasMessage("Query failed: nothing named GADGETS is available on this connection;"
                        + " the schema text lists what you can read");
    }

    /** A session variable would stay on the pooled connection for later queries. */
    @Test
    void rejectsSetFunction() {
        assertThatThrownBy(() -> executor.executeQuery("SELECT SET(@country, 'EE') AS v"))
                .isInstanceOf(ToolException.class)
                .hasMessage("The function SET is not available on this connection.");
    }

    /** H2 would run both statements, so the query is rejected before the database gets it. */
    @Test
    void rejectsSecondStatementWithoutRunningAny() {
        assertThatThrownBy(() -> executor.executeQuery("SELECT name FROM widgets; DELETE FROM widgets"))
                .isInstanceOf(ToolException.class)
                .hasMessage("Send one statement: this connection runs a single SELECT at a time.");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM widgets", Integer.class))
                .isEqualTo(2);
    }

    @Test
    void ignoresQuotedTextAndCommentsInChecks() {
        assertThat(executor.executeQuery("-- the widgets\nSELECT name AS \"Table (name)\" FROM widgets"
                        + " WHERE name <> 'a; SET(x)' /* ; */"))
                .hasSize(2);
    }

    @Test
    void returnsDatabaseMessageForFailedQuery() {
        assertThatThrownBy(() -> executor.executeQuery("SELECT nothing FROM widgets"))
                .isInstanceOf(ToolException.class)
                .hasMessageStartingWith("Query failed: Column \"NOTHING\" not found")
                .hasCauseInstanceOf(DataAccessException.class);
    }

    @Test
    void truncatesLongDatabaseMessage() {
        var query = "SELECT nothing FROM widgets WHERE name = '" + "x".repeat(500) + "'";

        assertThatThrownBy(() -> executor.executeQuery(query))
                .isInstanceOf(ToolException.class)
                .hasMessageStartingWith("Query failed: Column \"NOTHING\" not found")
                .hasMessageEndingWith("…")
                .satisfies(e -> assertThat(e.getMessage()).hasSize("Query failed: ".length() + 400 + 1));
    }

    /** The database's message quotes the value that could not be converted. The model must never get row data. */
    @Test
    void hidesRowValueOfFailedConversion() {
        assertThatThrownBy(() -> executor.executeQuery("SELECT CAST(name AS INT) FROM widgets"))
                .isInstanceOf(ToolException.class)
                .hasMessage("Query failed: a value in the data could not be converted or computed (SQL state 22018);"
                        + " check the casts, the literals and the arithmetic");
    }

    /**
     * These functions parse, decode or format a value. When they fail, the database's message contains the value, and
     * the SQL state is not a data exception. The model gets only the SQL state.
     */
    @Test
    void hidesRowValuesInFunctionErrors() {
        for (var expression : List.of(
                "PARSEDATETIME(name, 'yyyy')",
                "STRINGDECODE(name || '\\z')",
                "TO_CHAR(CURRENT_TIMESTAMP, name)",
                "FORMATDATETIME(CURRENT_TIMESTAMP, name)",
                "RANDOM_UUID(LENGTH(name))")) {
            assertThatThrownBy(() -> executor.executeQuery("SELECT " + expression + " FROM people"))
                    .as(expression)
                    .isInstanceOf(ToolException.class)
                    .hasMessageMatching("Query failed: the database refused the query \\(SQL state \\w{5}\\);"
                            + " check the functions and the arguments they are given");
        }
    }

    /** For typical mistakes in a query, the model gets the database's own message, because it says what to correct. */
    @Test
    void returnsDatabaseMessageForCommonQueryMistakes() {
        var mistakes = new LinkedHashMap<String, String>();
        mistakes.put("SELECT name, COUNT(*) FROM widgets", "must be in the GROUP BY list");
        mistakes.put("SELECT NOPE(1)", "Function \"NOPE\" not found");
        mistakes.put("SELECT name FORM widgets", "Syntax error in SQL statement");
        mistakes.put("SELECT 1 AS select", "Syntax error in SQL statement");
        mistakes.put("SELECT id FROM widgets a, widgets b", "Ambiguous column name \"ID\"");
        mistakes.put("SELECT id FROM widgets UNION SELECT id, name FROM widgets", "Column count does not match");
        mistakes.put("SELECT * FROM (SELECT 1, 2) AS t(a, a)", "Duplicate column name \"A\"");
        mistakes.put("SELECT name FROM widgets WHERE id = ?", "Parameter \"#1\" is not set");
        mistakes.put(
                "SELECT (SELECT name FROM widgets) FROM (VALUES (1)) v", "Scalar subquery contains more than one row");
        mistakes.put("SELECT * FROM widgets WHERE COUNT(*) > 1", "Invalid use of aggregate function \"COUNT(*)\"");
        mistakes.put("SELECT name FROM widgets ORDER BY 3", "Order by expression \"3\" must be in the result list");
        mistakes.put("SELECT * FROM widgets WHERE id = CURRENT_DATE", "Values of types \"INTEGER\" and \"DATE\"");
        mistakes.put("SELECT CAST(name AS nope) FROM widgets", "Unknown data type: \"NOPE\"");

        mistakes.forEach((query, said) -> assertThatThrownBy(() -> executor.executeQuery(query))
                .as(query)
                .isInstanceOf(ToolException.class)
                .hasMessageStartingWith("Query failed: ")
                .hasMessageContaining(said));
    }

    /** The model gets the database's timeout message, so that it can narrow the query. */
    @Test
    void returnsDatabaseMessageForTimeout() {
        var impatient = new JdbcTemplate(db);
        impatient.setQueryTimeout(1);
        var timed = new JdbcQueryExecutor(() -> impatient, new PackData());

        assertThatThrownBy(() -> timed.executeQuery("SELECT COUNT(*) FROM numbers a, numbers b, numbers c, numbers d"))
                .isInstanceOf(ToolException.class)
                .hasMessageContaining("Statement was canceled or the session timed out");
    }

    /**
     * H2 reports an unexpected Java exception as a general error with the exception's message. For a text that is
     * repeated beyond the maximum array size, that message is a number that comes from the length of the text. The
     * state of a general error is not in the list of states whose message contains only the query, so the model does
     * not get the message.
     */
    @Test
    void hidesDatabaseMessageOfGeneralError() throws SQLException {
        var overflowing = failingWith(new SQLException("-18", "HY000", 50000));
        var failing = new JdbcQueryExecutor(() -> new JdbcTemplate(overflowing), new PackData());

        assertThatThrownBy(() -> failing.executeQuery("SELECT 1"))
                .isInstanceOf(ToolException.class)
                .hasMessage("Query failed: the database refused the query (SQL state HY000);"
                        + " check the functions and the arguments they are given");
    }

    /**
     * Covers a database that H2 has closed, for example after an out-of-memory error, and a connection that cannot be
     * opened. The query is not wrong in these cases, and every retry is a paid model call.
     */
    @Test
    void tellsModelToStopWhenDatabaseIsUnavailable() throws SQLException {
        var shutDown =
                failingWith(new SQLNonTransientConnectionException("The database has been closed", "90098", 90098));
        var closed = new JdbcQueryExecutor(() -> new JdbcTemplate(shutDown), new PackData());
        var unreachable = mock(DataSource.class);
        when(unreachable.getConnection()).thenThrow(new SQLException("Connection refused", "08001"));
        var gone = new JdbcQueryExecutor(() -> new JdbcTemplate(unreachable), new PackData());

        assertThatThrownBy(() -> closed.executeQuery("SELECT 1"))
                .isInstanceOf(ToolException.class)
                .hasMessage("Query failed: the database is not available right now (SQL state 90098); do not run"
                        + " another query, tell the user to try again later");
        assertThatThrownBy(() -> gone.executeQuery("SELECT 1"))
                .isInstanceOf(ToolException.class)
                .hasMessage("Query failed: the database is not available right now (SQL state 08001); do not run"
                        + " another query, tell the user to try again later");
    }

    /** Creates a data source for an H2 connection that throws {@code failure} for every statement. */
    private static DataSource failingWith(SQLException failure) throws SQLException {
        var metaData = mock(DatabaseMetaData.class);
        when(metaData.getDatabaseProductName()).thenReturn("H2");
        var connection = mock(Connection.class);
        when(connection.getMetaData()).thenReturn(metaData);
        when(connection.prepareStatement(anyString())).thenThrow(failure);
        var source = mock(DataSource.class);
        when(source.getConnection()).thenReturn(connection);
        return source;
    }

    /**
     * An exception that is not a {@code DataAccessException} is not converted to a {@code ToolException}. The model
     * cannot fix such a failure by changing the query.
     */
    @Test
    void propagatesFailureThatIsNotDatabaseError() {
        var broken = new JdbcQueryExecutor(
                () -> {
                    throw new IllegalStateException("no connection");
                },
                new PackData());

        assertThatThrownBy(() -> broken.executeQuery("SELECT 1"))
                .isInstanceOf(IllegalStateException.class)
                .isNotInstanceOf(ToolException.class);
    }

    @Test
    void getsConnectionFromSupplierOnEveryQuery() {
        var current = new JdbcTemplate[] {jdbc};
        var switching = new JdbcQueryExecutor(() -> current[0], new PackData());
        assertThat(switching.executeQuery("SELECT name FROM widgets")).hasSize(2);

        var other = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("providertest-other")
                .build();
        try {
            current[0] = new JdbcTemplate(other);
            current[0].execute("CREATE TABLE widgets (id INT PRIMARY KEY)");

            assertThat(switching.executeQuery("SELECT * FROM widgets")).isEmpty();
        } finally {
            other.shutdown();
        }
    }
}
