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
 * Every query runs on a read-only connection whose database account can read only the views of the selected region or
 * country (see {@code ScopedConnections}). The executor gets the connection from the supplier on every query, so a
 * change of the user or of the country filter applies to the next query.
 * <p>
 * {@link #executeQuery} rejects some statements before they reach the database. These checks give the model a clear
 * error text and protect the in-memory database from queries that need too much memory. They are not the security
 * control. The grants of the database account are.
 */
public class JdbcQueryExecutor implements QueryExecutor {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcQueryExecutor.class);

    /**
     * H2 functions that a query must not call. Each of them needs administrator rights, can generate millions of rows,
     * changes a session variable of the pooled connection, or returns information about a table that the account cannot
     * read.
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

    private static final Pattern QUOTED_OR_COMMENT =
            Pattern.compile("'(?:[^']|'')*'|\"(?:[^\"]|\"\")*\"|--[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL);

    /**
     * Every recursive query is rejected, also one with a small bound, because this check cannot evaluate the bound. A
     * recursive query that counts to a hundred million uses all heap memory before the timeout or the row limit stops
     * it. H2 closes the whole in-memory database when a statement runs out of memory.
     */
    private static final Pattern RECURSIVE = Pattern.compile("\\bRECURSIVE\\b", Pattern.CASE_INSENSITIVE);

    /** As a string length or a range size, a number with nine or more digits means gigabytes of memory. */
    private static final Pattern HUGE_LITERAL = Pattern.compile("\\b\\d{9,}\\b");

    /**
     * Matches string literals and comments, but not quoted identifiers. The catalogue check removes only these, so that
     * it still finds a quoted {@code "INFORMATION_SCHEMA"}.
     */
    private static final Pattern TEXT_OR_COMMENT =
            Pattern.compile("'(?:[^']|'')*'|--[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL);

    /**
     * H2 lets every account read {@code INFORMATION_SCHEMA}. It lists the tables of the whole database, not only the
     * views that the account can read.
     */
    private static final Pattern CATALOGUE = Pattern.compile("information_schema", Pattern.CASE_INSENSITIVE);

    private static final Set<String> NAME_NOT_AVAILABLE = Set.of("42S02", "90079", "90096");

    private static final Pattern QUOTED_NAME = Pattern.compile("\"([^\"]+)\"");

    private static final String SELECT = "SELECT";

    private static final String WITH = "WITH";

    private static final int ERROR_MESSAGE_LENGTH = 400;

    /**
     * The query timeout limits the run time of a query but not its memory. H2 builds the complete result before the
     * first row is read, so a query with a missing join condition uses all heap memory in seconds. The statement
     * therefore sets the database's own row limit to one row more than this value, and a result with that extra row is
     * rejected.
     */
    private static final int MAX_ROWS = 10_000;

    private static final String DATA_EXCEPTION = "22";

    /**
     * SQL states whose error message contains only text from the query. The model gets these messages, because it needs
     * them to correct the query. The message of any other state can contain a value from a row, and the model must
     * never get row data.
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
        LOG.debug("Query: {}", sql);
        try {
            // Running SQL from the model is intended here. The account can read only the filtered views, so a query
            // on anything else fails at the database.
            return connection
                    .get()
                    .query(con -> oneRowPastTheCap(con.prepareStatement(sql)), JdbcQueryExecutor::rowsUpToTheCap);
        } catch (DataAccessException e) {
            // The model gets an error text and can correct the query in the same request.
            throw new ToolException("Query failed: " + forTheModel(e), e);
        }
    }

    private static PreparedStatement oneRowPastTheCap(PreparedStatement statement) throws SQLException {
        statement.setMaxRows(MAX_ROWS + 1);
        return statement;
    }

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
     * Returns the error text that the model gets when the database fails a query.
     * <p>
     * When the database is unavailable, the text tells the model to stop. The query is not wrong, and every retry is a
     * paid model call.
     * <p>
     * The text is the same for a table that does not exist and for a table that the account has no rights for. The
     * model therefore cannot find out which other tables exist.
     */
    private static String forTheModel(DataAccessException e) {
        var sql = sqlException(e);
        var state = sql == null ? null : sql.getSQLState();
        if (e instanceof DataAccessResourceFailureException) {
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
