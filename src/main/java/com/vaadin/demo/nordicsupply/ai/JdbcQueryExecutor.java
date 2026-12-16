package com.vaadin.demo.nordicsupply.ai;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import com.vaadin.flow.component.ai.provider.QueryExecutor;
import com.vaadin.flow.component.ai.provider.ToolException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.ColumnMapRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;

import com.vaadin.demo.nordicsupply.config.PackData;
import com.vaadin.demo.nordicsupply.util.Errors;

/**
 * Runs the SQL that the model writes. It is the {@link QueryExecutor} that the grid and chart controllers of Vaadin's
 * AI components use for their database tools.
 * <p>
 * The model reads the schema text from {@link #getSchema()} and writes a query. The rows of the query go to the
 * component that requested them, a grid or a chart. The model never receives rows. It receives only the tool's
 * confirmation or, when a query fails, an error text that helps it to correct the query.
 * <p>
 * The database decides which rows a query returns. Every query runs on a read-only connection for the region of the
 * selected demo user, or for the one country that is selected in the Dashboard country filter. The database account
 * of that connection can read only views that filter by these countries (see {@code ScopedConnections}). The
 * executor gets the connection from the supplier on every query, so a change of the user or of the country filter
 * applies to the next query.
 * <p>
 * {@link #executeQuery} rejects some statements before they reach the database. These checks give the model a clear
 * error text and protect the in-memory database from queries that need too much memory. They are not the security
 * control. The grants of the database account are.
 */
public class JdbcQueryExecutor implements QueryExecutor {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcQueryExecutor.class);

    /**
     * H2 functions that a query must not call. A query that calls one of them is rejected with a text that names the
     * function, so the model can correct the query in the same request.
     * <ul>
     * <li>{@code FILE_READ}, {@code FILE_WRITE}, {@code CSVREAD}, {@code CSVWRITE} and {@code LINK_SCHEMA} need
     * administrator rights. The database would reject them anyway. The check only gives a clearer error text.</li>
     * <li>{@code TABLE}, {@code TABLE_DISTINCT} and {@code SYSTEM_RANGE} generate rows. One call can produce millions
     * of rows.</li>
     * <li>{@code SET} changes a session variable. The connection is pooled, so a later query would get the changed
     * value.</li>
     * <li>{@code DISK_SPACE_USED}, {@code DATA_TYPE_SQL} and {@code ESTIMATED_ENVELOPE} return information about a
     * table that the account cannot read.</li>
     * </ul>
     * This check is not a security control, because a function name that is written differently passes it. The grants
     * of the database account protect the data. Only the query timeout stops a query that runs too long.
     */
    private static final Set<String> DENIED_FUNCTIONS = Set.of(
            "FILE_READ",
            "FILE_WRITE",
            "CSVREAD",
            "CSVWRITE",
            "LINK_SCHEMA",
            "TABLE",
            "TABLE_DISTINCT",
            "SYSTEM_RANGE",
            "SET",
            "DISK_SPACE_USED",
            "DATA_TYPE_SQL",
            "ESTIMATED_ENVELOPE");

    private static final Pattern DENIED_CALL =
            Pattern.compile("\\b(" + String.join("|", DENIED_FUNCTIONS) + ")\\s*\\(", Pattern.CASE_INSENSITIVE);

    /** Matches string literals, quoted identifiers and comments. The checks remove them and test only the SQL code. */
    private static final Pattern QUOTED_OR_COMMENT =
            Pattern.compile("'(?:[^']|'')*'|\"(?:[^\"]|\"\")*\"|--[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL);

    /**
     * Matches the keyword {@code RECURSIVE}. Every recursive query is rejected, also one with a small bound, because
     * this check cannot evaluate the bound. A recursive query that counts to a hundred million uses all heap memory
     * before the timeout or the row limit stops it. H2 closes the whole in-memory database when a statement runs out
     * of memory.
     * <p>
     * This check is incomplete on purpose, like the other checks. It covers what a model is likely to write. For the
     * remaining cases, the demo relies on the deployment, which restarts the application when the database is closed.
     */
    private static final Pattern RECURSIVE = Pattern.compile("\\bRECURSIVE\\b", Pattern.CASE_INSENSITIVE);

    /**
     * Matches a number with nine or more digits outside quoted text. As a string length or a range size, such a number
     * means gigabytes of memory. The check does not find a number that is written in quotes, in hexadecimal, or as a
     * power or a product. It also does not find a smaller count that is applied to a long text.
     */
    private static final Pattern HUGE_LITERAL = Pattern.compile("\\b\\d{9,}\\b");

    /**
     * Matches string literals and comments, but not quoted identifiers. The catalogue check removes only these, so
     * that it still finds a quoted {@code "INFORMATION_SCHEMA"}.
     */
    private static final Pattern TEXT_OR_COMMENT =
            Pattern.compile("'(?:[^']|'')*'|--[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL);

    /**
     * Matches the name of H2's catalogue schema. H2 lets every account read it, and it lists the tables of the whole
     * database, not only the views that the account can read. The model must use the schema text instead.
     */
    private static final Pattern CATALOGUE = Pattern.compile("information_schema", Pattern.CASE_INSENSITIVE);

    /**
     * SQL states for a name that the account cannot use. Either the table or schema does not exist, or the account has
     * no rights for it.
     */
    private static final Set<String> NAME_NOT_AVAILABLE = Set.of("42S02", "90079", "90096");

    /** Matches the first quoted name in the database's error message. It is the name that the database rejected. */
    private static final Pattern QUOTED_NAME = Pattern.compile("\"([^\"]+)\"");

    /** A query must start with one of these two keywords. */
    private static final String SELECT = "SELECT";

    private static final String WITH = "WITH";

    /** Maximum length of a database error message that the model gets. This is enough to correct a query. */
    private static final int ERROR_MESSAGE_LENGTH = 400;

    /**
     * Maximum number of rows that a query may return. The query timeout limits the run time of a query but not its
     * memory. H2 builds the complete result before the first row is read, so a query with a missing join condition
     * uses all heap memory in seconds. The statement therefore sets the database's own row limit to one row more than
     * this value. A result with that extra row is rejected, and the error text tells the model to aggregate or narrow
     * the query.
     */
    private static final int MAX_ROWS = 10_000;

    /** SQL state class 22, data exception. A value could not be converted or is out of range. */
    private static final String DATA_EXCEPTION = "22";

    /**
     * SQL states whose error message contains only text from the query: the SQL that the model wrote and the names in
     * it. The model gets these messages unchanged, because it needs them to correct the query. The states cover a
     * syntax error, an unknown column or function, a column that is missing from GROUP BY, an ambiguous name, types
     * that cannot be compared, a subquery with more than one row, a wrong column count and a timeout.
     * <p>
     * The message of any other state can contain a value from a row, for example a date that could not be parsed, an
     * invalid format string or a number that comes from the length of a value. The model does not get these messages.
     */
    private static final Set<String> QUOTES_ONLY_THE_QUERY = Set.of(
            "42000", "42001", "42S21", "42S22", "21S02", "57014", "90012", "90016", "90022", "90053", "90054", "90059",
            "90068", "90110", "HY004");

    private static final String SCHEMA_TEXT = "sql/ai-schema-h2.txt";

    private final transient Supplier<JdbcTemplate> connection;
    private final String schema;

    public JdbcQueryExecutor(Supplier<JdbcTemplate> connection, PackData pack) {
        this.connection = connection;
        this.schema = schemaText(pack);
    }

    /**
     * Returns the schema text that describes the tables to the model. The text tells the model to write today's date
     * as a literal and not to use the database's clock. The date is not part of this text. The orchestrator sends it
     * with every request as session context (see {@code DemoClock.sessionContext()}).
     */
    @Override
    public String getSchema() {
        return schema;
    }

    @Override
    public List<Map<String, Object>> executeQuery(String sql) {
        // The checks test the SQL without quoted text, comments and the trailing semicolons that H2 accepts.
        var code = QUOTED_OR_COMMENT.matcher(sql).replaceAll(" ").strip().replaceAll("[;\\s]+$", "");
        if (!code.regionMatches(true, 0, SELECT, 0, SELECT.length())
                && !code.regionMatches(true, 0, WITH, 0, WITH.length())) {
            throw new ToolException("Only SELECT statements are allowed on this connection.");
        }
        if (code.contains(";")) {
            // H2 would also run the statements after the first one, on a pooled connection that later queries reuse.
            throw new ToolException("Send one statement: this connection runs a single SELECT at a time.");
        }
        var denied = DENIED_CALL.matcher(code);
        if (denied.find()) {
            throw new ToolException("The function " + denied.group(1).toUpperCase(Locale.ROOT)
                    + " is not available on this connection.");
        }
        if (RECURSIVE.matcher(code).find()) {
            throw new ToolException("Recursive queries are not available on this connection.");
        }
        if (HUGE_LITERAL.matcher(code).find()) {
            throw new ToolException("A number of nine or more digits is not needed here; use a smaller literal.");
        }
        if (CATALOGUE.matcher(TEXT_OR_COMMENT.matcher(sql).replaceAll(" ")).find()) {
            throw new ToolException(
                    "The catalogue is not available on this connection; the schema text lists the tables and their"
                            + " columns.");
        }
        // The log shows a developer which queries created a widget. The rows are not logged.
        LOG.debug("Query: {}", sql);
        try {
            // Running SQL from the model is intended here. The account can read only the filtered views, so a query
            // on anything else fails at the database.
            return connection
                    .get()
                    .query(con -> oneRowPastTheCap(con.prepareStatement(sql)), JdbcQueryExecutor::rowsUpToTheCap);
        } catch (DataAccessException e) {
            // The model gets an error text and can correct the query in the same request. The cause keeps the
            // database's exception for the log.
            throw new ToolException("Query failed: " + forTheModel(e), e);
        }
    }

    /** Sets the database's own row limit to {@code MAX_ROWS + 1}, so that the database stops there too. */
    private static PreparedStatement oneRowPastTheCap(PreparedStatement statement) throws SQLException {
        statement.setMaxRows(MAX_ROWS + 1);
        return statement;
    }

    /** Reads the rows as column maps. Throws a {@link ToolException} when there are more than {@code MAX_ROWS} rows. */
    private static List<Map<String, Object>> rowsUpToTheCap(ResultSet rs) throws SQLException {
        var mapper = new ColumnMapRowMapper();
        var rows = new ArrayList<Map<String, Object>>();
        while (rs.next()) {
            if (rows.size() == MAX_ROWS) {
                throw new ToolException("The query returns more than " + MAX_ROWS + " rows; aggregate or narrow it.");
            }
            rows.add(mapper.mapRow(rs, rows.size()));
        }
        return rows;
    }

    /**
     * Returns the error text that the model gets when the database fails a query. The text depends on the failure:
     * <ul>
     * <li>The database cannot run any query, for example because H2 closed it after an out-of-memory error or the
     * connection is lost. The text says that the database is unavailable and tells the model to stop. The query is
     * not wrong, and every retry is a paid model call.</li>
     * <li>The account cannot use a name. The text is the same for a table that does not exist and for a table that
     * the account has no rights for. The model therefore cannot find out which other tables exist.</li>
     * <li>The SQL state is in {@link #QUOTES_ONLY_THE_QUERY}, or the exception has no SQL state. The text is the
     * database's own message, which says what to correct.</li>
     * <li>Any other SQL state. The text contains only the state and a hint what to check. The database's message can
     * contain a value from a row, and the model must never get row data.</li>
     * </ul>
     */
    private static String forTheModel(DataAccessException e) {
        var sql = sqlException(e);
        var state = sql == null ? null : sql.getSQLState();
        if (e instanceof DataAccessResourceFailureException) {
            // Spring throws this exception when the database or the connection is not available. H2 closes the whole
            // in-memory database after an out-of-memory error, and then every pooled connection fails.
            return "the database is not available right now" + (state == null ? "" : " (SQL state " + state + ")")
                    + "; do not run another query, tell the user to try again later";
        }
        if (state == null) {
            return Errors.rootMessage(e, ERROR_MESSAGE_LENGTH);
        }
        if (NAME_NOT_AVAILABLE.contains(state)) {
            var name = QUOTED_NAME.matcher(String.valueOf(sql.getMessage()));
            return "nothing named " + (name.find() ? name.group(1) : "that")
                    + " is available on this connection; the schema text lists what you can read";
        }
        if (QUOTES_ONLY_THE_QUERY.contains(state)) {
            return Errors.rootMessage(e, ERROR_MESSAGE_LENGTH);
        }
        return state.startsWith(DATA_EXCEPTION)
                ? "a value in the data could not be converted or computed (SQL state " + state
                        + "); check the casts, the literals and the arithmetic"
                : "the database refused the query (SQL state " + state
                        + "); check the functions and the arguments they are given";
    }

    /** Returns the first exception in the cause chain that has a SQL state, or {@code null} when there is none. */
    private static SQLException sqlException(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                return sql;
            }
        }
        return null;
    }

    private static String schemaText(PackData pack) {
        try {
            return pack.read(SCHEMA_TEXT);
        } catch (IOException e) {
            throw new UncheckedIOException("the dataset has no " + SCHEMA_TEXT, e);
        }
    }
}
