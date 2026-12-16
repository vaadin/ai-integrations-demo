package com.vaadin.demo.nordicsupply.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import com.vaadin.demo.nordicsupply.ai.JdbcQueryExecutor;
import com.vaadin.demo.nordicsupply.session.Scope;
import com.vaadin.demo.nordicsupply.session.Scopes;

/**
 * Checks what the connection of each region and of each country can read: the rows of its own countries, through its
 * own schema of views, and nothing else.
 */
@SpringBootTest
class ScopedConnectionsTest {

    private static final String COUNTRIES = "SELECT DISTINCT country FROM customers";

    /** The views of tables without customer data. Every scope reads all their rows. */
    private static final Set<String> CATALOGUE = Set.of(
            "WAREHOUSES",
            "CATEGORIES",
            "SUPPLIERS",
            "PRODUCTS",
            "PRICE_HISTORY",
            "PROMOTIONS",
            "INVENTORY",
            "STOCK_MOVEMENTS",
            "PRODUCT_CURRENT_PRICES",
            "STAFF");

    /**
     * All other views except {@code customers}. An entry has the view, its foreign key column and the parent view that
     * the foreign key refers to.
     */
    private static final List<List<String>> OWNERSHIP = List.of(
            List.of("delivery_addresses", "customer_id", "customers"),
            List.of("orders", "customer_id", "customers"),
            List.of("order_lines", "order_id", "orders"),
            List.of("shipments", "order_id", "orders"),
            List.of("shipment_lines", "shipment_id", "shipments"),
            List.of("delivery_events", "shipment_id", "shipments"),
            List.of("claims", "customer_id", "customers"),
            List.of("claim_lines", "claim_id", "claims"),
            List.of("return_authorisations", "customer_id", "customers"),
            List.of("return_lines", "return_id", "return_authorisations"),
            List.of("credit_notes", "customer_id", "customers"),
            List.of("late_shipments", "customer_id", "customers"),
            List.of("open_claims", "customer_id", "customers"));

    @Autowired
    private ScopedConnections connections;

    @Autowired
    private PackData pack;

    @Autowired
    private DataSource dataSource;

    /** A model often writes these words as column aliases for a chart. H2 treats them as keywords by default. */
    @Test
    void allowsH2KeywordsAsColumnAliases() {
        for (var scope : Scopes.all()) {
            assertThat(connections
                            .templateFor(scope)
                            .queryForMap("SELECT 1 AS value, 2026 AS year, 9 AS month, 7 AS day, 10 AS hour,"
                                    + " 30 AS minute, 15 AS second, 'k' AS key"))
                    .as(scope.key())
                    .containsKeys("VALUE", "YEAR", "MONTH", "DAY", "HOUR", "MINUTE", "SECOND", "KEY");
        }
    }

    /** The views are created from {@code Scope.countries()}, so the database filters by the countries of the scope. */
    @Test
    void scopeReadsCustomersOfItsCountriesOnly() {
        for (var scope : Scopes.all()) {
            assertThat(connections.templateFor(scope).queryForList(COUNTRIES, String.class))
                    .as(scope.key())
                    .containsExactlyInAnyOrderElementsOf(scope.countries());
        }
    }

    /**
     * Every row with customer data belongs to exactly one of the three regions. Every region reads all rows of the
     * catalogue views.
     */
    @Test
    void regionsPartitionCustomerRowsAndShareCatalogueViews() {
        var admin = new JdbcTemplate(dataSource);
        var views = admin.queryForList(
                "SELECT table_name FROM information_schema.views WHERE table_schema = ?",
                String.class,
                ScopedConnections.schemaFor(Scopes.FI_EE).toUpperCase());
        // the catalogue views, the customers view, and the views in OWNERSHIP
        assertThat(views).hasSize(CATALOGUE.size() + 1 + OWNERSHIP.size());
        for (var view : views) {
            var all = admin.queryForObject("SELECT COUNT(*) FROM public." + view, Long.class);
            var regions = new ArrayList<Long>();
            for (var scope : List.of(Scopes.FI_EE, Scopes.SE_NO, Scopes.DK_DE)) {
                regions.add(count(connections.templateFor(scope), view));
            }
            assertThat(count(connections.templateFor(Scopes.ALL), view))
                    .as(view)
                    .isEqualTo(all);
            if (CATALOGUE.contains(view)) {
                assertThat(regions).as(view).containsOnly(all);
            } else {
                assertThat(regions.stream().mapToLong(Long::longValue).sum())
                        .as(view)
                        .isEqualTo(all);
                assertThat(regions).as(view).allMatch(n -> n < all);
            }
        }
    }

    /**
     * The row counts of a region's countries add up to the row count of the region, so the country filter loses no
     * rows. Every country reads all rows of the catalogue views.
     */
    @Test
    void countriesPartitionRowsOfTheirRegion() {
        var views = new JdbcTemplate(dataSource)
                .queryForList(
                        "SELECT table_name FROM information_schema.views WHERE table_schema = ?",
                        String.class,
                        ScopedConnections.schemaFor(Scopes.FI).toUpperCase());
        assertThat(views).hasSize(CATALOGUE.size() + 1 + OWNERSHIP.size());
        for (var region : Scopes.roleScopes()) {
            var countries = Scopes.filtersWithin(region).stream().skip(1).toList();
            for (var view : views) {
                var whole = count(connections.templateFor(region), view);
                var parts = countries.stream()
                        .map(country -> count(connections.templateFor(country), view))
                        .toList();
                if (CATALOGUE.contains(view)) {
                    assertThat(parts).as(region.key() + " " + view).containsOnly(whole);
                } else {
                    assertThat(parts.stream().mapToLong(Long::longValue).sum())
                            .as(region.key() + " " + view)
                            .isEqualTo(whole);
                }
            }
        }
    }

    /** Every row that a scope can read must refer to a parent row that the scope can also read. */
    @Test
    void scopeReadsNoRowWithoutItsParentRow() {
        for (var scope : Scopes.all()) {
            assertThat(orphans(scope)).as(scope.key()).isEmpty();
        }
    }

    /**
     * H2 runs a subquery over a view again for every outer row when it cannot cache the view. The views therefore
     * contain their countries as literals. The test runs subqueries that a model typically writes, with a timeout of
     * five seconds.
     */
    @Test
    void runsSubqueriesOverViewsWithinTimeout() {
        var lars = connections.templateFor(Scopes.FI_EE);
        lars.setQueryTimeout(5);

        for (var shape : List.of(
                "SELECT COUNT(*) FROM customers WHERE id NOT IN (SELECT customer_id FROM orders)",
                "SELECT status, COUNT(*) FROM orders WHERE customer_id IN"
                        + " (SELECT id FROM customers WHERE city = 'Tallinn') GROUP BY status",
                "SELECT COUNT(*) FROM order_lines WHERE order_id IN (SELECT id FROM orders WHERE status = 'SHIPPED')",
                "SELECT movement_type, COUNT(*) FROM stock_movements sm WHERE EXISTS"
                        + " (SELECT 1 FROM shipments s WHERE s.shipment_number = sm.reference) GROUP BY movement_type")) {
            assertThat(lars.queryForList(shape)).as(shape).isNotEmpty();
        }
    }

    /** The counts for the region Finland and Estonia are the ones that the application's own lists show. */
    @Test
    void executorReturnsRowCountsOfRegion() {
        var executor = new JdbcQueryExecutor(() -> connections.templateFor(Scopes.FI_EE), pack);

        assertThat(executor.executeQuery("SELECT COUNT(*) AS n FROM customers"))
                .singleElement()
                .satisfies(row -> assertThat(row.get("N")).isEqualTo(805L));
        assertThat(executor.executeQuery("SELECT COUNT(*) AS n FROM orders"))
                .singleElement()
                .satisfies(row -> assertThat(row.get("N")).isEqualTo(4_191L));
    }

    @Test
    void accountsCannotReadPublicSchema() {
        var tables = new JdbcTemplate(dataSource)
                .queryForList(
                        "SELECT table_name FROM information_schema.tables WHERE table_schema = 'PUBLIC'", String.class);
        assertThat(tables).contains("CUSTOMERS", "SCOPE_ASSIGNMENT", "ACTIVITY_LOG");
        for (var scope : Scopes.all()) {
            for (var table : tables) {
                assertThatThrownBy(() -> connections
                                .templateFor(scope)
                                .queryForObject("SELECT COUNT(*) FROM public." + table, Long.class))
                        .as(scope.key() + " " + table)
                        .hasMessageContaining("Not enough rights for object \"PUBLIC." + table + "\"");
            }
        }
    }

    @Test
    void accountCannotReadSchemaOfOtherRegion() {
        assertThatThrownBy(() -> connections
                        .templateFor(Scopes.FI_EE)
                        .queryForObject("SELECT COUNT(*) FROM scoped_se_no.customers", Long.class))
                .hasMessageContaining("Not enough rights for object \"SCOPED_SE_NO.CUSTOMERS\"");
    }

    /** The error text is the same in both cases, so the model cannot find out whether a table exists. */
    @Test
    void reportsForbiddenAndMissingNamesWithSameText() {
        var executor = new JdbcQueryExecutor(() -> connections.templateFor(Scopes.FI_EE), pack);

        assertThatThrownBy(() -> executor.executeQuery("SELECT COUNT(*) FROM public.users"))
                .hasMessage("Query failed: nothing named PUBLIC.USERS is available on this connection;"
                        + " the schema text lists what you can read");
        assertThatThrownBy(() -> executor.executeQuery("SELECT COUNT(*) FROM public.nothing"))
                .hasMessage("Query failed: nothing named NOTHING is available on this connection;"
                        + " the schema text lists what you can read");
        assertThatThrownBy(() -> executor.executeQuery("SELECT COUNT(*) FROM elsewhere.customers"))
                .hasMessage("Query failed: nothing named ELSEWHERE is available on this connection;"
                        + " the schema text lists what you can read");
    }

    @Test
    void rejectsUnknownScope() {
        assertThatThrownBy(() -> connections.templateFor(Scope.of("fi_se", "Finland and Sweden", "FI", "SE")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("not a region or a country of the demo: fi_se");
    }

    private static long count(JdbcTemplate template, String view) {
        return template.queryForObject("SELECT COUNT(*) FROM " + view, Long.class);
    }

    /** Returns the views with rows whose parent row the scope cannot read. */
    private List<String> orphans(Scope scope) {
        return connections.templateFor(scope).execute((ConnectionCallback<List<String>>) con -> {
            try (var statement = con.createStatement()) {
                var found = new ArrayList<String>();
                for (var link : OWNERSHIP) {
                    try (var rs = statement.executeQuery("SELECT COUNT(*) FROM " + link.get(0) + " x WHERE NOT EXISTS"
                            + " (SELECT 1 FROM " + link.get(2) + " p WHERE p.id = x." + link.get(1) + ")")) {
                        rs.next();
                        if (rs.getLong(1) > 0) {
                            found.add(link.get(0));
                        }
                    }
                }
                return found;
            }
        });
    }
}
