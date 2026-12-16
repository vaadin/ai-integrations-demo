package com.vaadin.demo.nordicsupply.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import javax.sql.DataSource;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import com.vaadin.demo.nordicsupply.session.Scope;
import com.vaadin.demo.nordicsupply.session.Scopes;

/**
 * Creates the application's data source for the in-memory H2 database and fills the database at start-up. The load
 * runs these steps in order:
 * <ol>
 * <li>The schema script of the bundled dataset.</li>
 * <li>The loader script of the bundled dataset. It reads the CSV files from the classpath with H2's
 * {@code CSVREAD}.</li>
 * <li>The application's own set-up scripts in {@code db/setup}, in file-name order.</li>
 * <li>{@code db/scoped-views.sql}, once per region and once per country. Each run creates one schema of views that
 * are filtered by the countries of that scope.</li>
 * </ol>
 * The database exists only while the JVM runs. Every start builds it again, so there are no migrations. To change
 * what the application adds to the dataset, change these scripts.
 * <p>
 * The load runs inside the factory method of the data source. Every bean that depends on the data source therefore
 * gets a database that is already filled.
 */
@Configuration
public class DataConfig {

    private static final Logger LOG = LoggerFactory.getLogger(DataConfig.class);

    /** JDBC URL of the in-memory database without connection options. {@link ScopedConnections} uses it too. */
    static final String DATABASE = "jdbc:h2:mem:aicases";

    /**
     * JDBC URL of the application's connection. {@code DB_CLOSE_DELAY=-1} keeps the database in memory while no
     * connection is open.
     */
    private static final String URL = DATABASE + ";DB_CLOSE_DELAY=-1";

    /** A small connection pool is enough for the demo. */
    private static final int POOL_SIZE = 8;

    /**
     * The classpath root that the loader script uses for the CSV files. The load replaces it with {@link #CSV_ROOT},
     * where the application keeps the files.
     */
    private static final String LOADER_CSV_ROOT = "classpath:/data/";

    private static final String CSV_ROOT = "classpath:/data/nordic_supply/csv/";

    /** The application's own scripts. They run after the dataset is loaded, in file-name order. */
    private static final String SETUP_SCRIPTS = "classpath:db/setup/*.sql";

    /**
     * The script that creates the filtered views and their database account. It runs once per region and once per
     * country, with its placeholders replaced.
     */
    private static final String SCOPED_VIEWS = "db/scoped-views.sql";

    @Bean
    public PackData packData() {
        return new PackData();
    }

    @Bean
    public DataSource dataSource(PackData pack) throws IOException, SQLException {
        var ds = new HikariDataSource();
        ds.setJdbcUrl(URL);
        ds.setUsername("sa");
        ds.setPassword("");
        ds.setMaximumPoolSize(POOL_SIZE);
        load(ds, pack);
        return ds;
    }

    /**
     * Returns the views script for one scope. Replaces the placeholders with the scope's schema, its database account
     * and its countries as SQL string literals.
     */
    private static String scopedViews(String template, Scope scope) {
        var countries = scope.countries().stream().map(c -> "'" + c + "'").collect(Collectors.joining(", "));
        return template.replace("${schema}", ScopedConnections.schemaFor(scope))
                .replace("${user}", ScopedConnections.userFor(scope))
                .replace("${countries}", countries);
    }

    private static EncodedResource text(String sql) {
        return new EncodedResource(new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
    }

    private static List<Resource> setupScripts() throws IOException {
        var scripts = new ArrayList<>(List.of(new PathMatchingResourcePatternResolver().getResources(SETUP_SCRIPTS)));
        scripts.sort(Comparator.comparing(Resource::getFilename));
        return scripts;
    }

    private static void load(DataSource ds, PackData pack) throws IOException, SQLException {
        LOG.info("loading the dataset into H2");
        long start = System.currentTimeMillis();
        try (var con = ds.getConnection()) {
            ScriptUtils.executeSqlScript(con, pack.resource("sql/schema-h2.sql"));
            var loader = pack.read("sql/load-h2-classpath.sql").replace(LOADER_CSV_ROOT, CSV_ROOT);
            ScriptUtils.executeSqlScript(con, text(loader));
            for (var script : setupScripts()) {
                ScriptUtils.executeSqlScript(con, new EncodedResource(script, StandardCharsets.UTF_8));
            }
            var views = new ClassPathResource(SCOPED_VIEWS).getContentAsString(StandardCharsets.UTF_8);
            for (var scope : Scopes.all()) {
                ScriptUtils.executeSqlScript(con, text(scopedViews(views, scope)));
            }
        }
        LOG.info("dataset and set-up scripts loaded into H2 in {} ms", System.currentTimeMillis() - start);
    }
}
