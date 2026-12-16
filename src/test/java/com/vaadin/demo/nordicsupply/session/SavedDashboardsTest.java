package com.vaadin.demo.nordicsupply.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.vaadin.flow.component.ai.chart.ChartConfigurationParser;
import com.vaadin.flow.component.ai.common.ChatMessage;
import com.vaadin.flow.component.charts.model.ChartType;
import com.vaadin.flow.spring.scopes.VaadinSessionScope;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

import com.vaadin.demo.nordicsupply.ai.JdbcQueryExecutor;
import com.vaadin.demo.nordicsupply.config.DemoClock;
import com.vaadin.demo.nordicsupply.config.PackData;
import com.vaadin.demo.nordicsupply.config.ScopedConnections;
import com.vaadin.demo.nordicsupply.data.SavedWidgetRepository;
import com.vaadin.demo.nordicsupply.domain.WidgetType;
import com.vaadin.demo.nordicsupply.session.SavedDashboards.Kept;

/** Tests the seeded dashboards from the database and the dashboards that are saved in a session. */
@SpringBootTest
class SavedDashboardsTest {

    /** The demo users and their regions, as assigned in {@code db/setup/10-demo-users.sql}. */
    private static final Map<Integer, Scope> USERS =
            Map.of(1, Scopes.ALL, 8, Scopes.FI_EE, 9, Scopes.SE_NO, 10, Scopes.DK_DE);

    private static final ZoneId HELSINKI = DemoClock.CLOCK.getZone();

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private SavedWidgetRepository seeds;

    @Autowired
    private ScopedConnections connections;

    @Autowired
    private PackData pack;

    @Autowired
    private ConfigurableListableBeanFactory beans;

    /** Creates the dashboards of a new session. */
    private SavedDashboards visit() {
        return new SavedDashboards(seeds);
    }

    /**
     * Without the session scope, the bean would be a singleton. Every user would then get the dashboards that other
     * users saved.
     */
    @Test
    void beanIsVaadinSessionScoped() {
        assertThat(beans.getBeanDefinition("savedDashboards").getScope())
                .isEqualTo(VaadinSessionScope.VAADIN_SESSION_SCOPE_NAME);
    }

    /**
     * Every demo user has a seeded dashboard with two to five widgets. Each widget has a chat with one user message
     * and one assistant message.
     */
    @Test
    void everyDemoUserHasSeededWidgetsWithChats() {
        var visit = visit();

        assertThat(visit.forUser(1, HELSINKI))
                .extracting(Kept::title, Kept::type)
                .containsExactly(
                        tuple("Late shipments, August 2026", WidgetType.CHART),
                        tuple("Claims open for over 7 days", WidgetType.GRID),
                        tuple("Order value by country, 2026", WidgetType.CHART),
                        tuple("Orders by channel, 2026", WidgetType.CHART));
        assertThat(USERS.keySet())
                .allSatisfy(user -> assertThat(visit.forUser(user, HELSINKI))
                        .as("user %d", user)
                        .hasSizeBetween(2, 5)
                        .allSatisfy(widget -> assertThat(widget.history())
                                .extracting(ChatMessage::role)
                                .containsExactly(ChatMessage.Role.USER, ChatMessage.Role.ASSISTANT)));
        assertThat(USERS.keySet())
                .extracting(user -> visit.forUser(user, HELSINKI).size())
                .contains(2, 5);
    }

    /** A table needs two dashboard columns to show its own columns. A chart fits in one dashboard column. */
    @Test
    void seededTablesSpanTwoColumnsAndChartsOne() {
        var visit = visit();

        USERS.keySet()
                .forEach(user -> visit.forUser(user, HELSINKI).forEach(widget -> {
                    var colspan = widget.stateJson() == null
                            ? 1
                            : JSON.readTree(widget.stateJson()).path("colspan").asInt(1);
                    assertThat(colspan).as(widget.title()).isEqualTo(widget.type() == WidgetType.GRID ? 2 : 1);
                }));
    }

    /**
     * The seeded dashboards demonstrate the chart types that a widget can have. A seeded chart without a stored
     * configuration is a column chart.
     */
    @Test
    void seededChartsCoverSeveralChartTypes() {
        var visit = visit();
        var kinds = new ArrayList<ChartType>();

        USERS.keySet()
                .forEach(user -> visit.forUser(user, HELSINKI).stream()
                        .filter(widget -> widget.type() == WidgetType.CHART)
                        .forEach(widget -> {
                            var look = widget.stateJson() == null
                                    ? null
                                    : JSON.readTree(widget.stateJson()).get("configuration");
                            kinds.add(
                                    look == null
                                            ? ChartType.COLUMN
                                            : ChartConfigurationParser.parse(look.toString())
                                                    .getChart()
                                                    .getType());
                        }));

        assertThat(kinds)
                .contains(
                        ChartType.COLUMN,
                        ChartType.BAR,
                        ChartType.LINE,
                        ChartType.AREA,
                        ChartType.AREASPLINE,
                        ChartType.PIE);
    }

    /**
     * The seeded replies must look like real model replies. The model does not see the query result, so a reply
     * cannot contain a number from the data. Years are allowed.
     */
    @Test
    void seededRepliesContainNoNumbersExceptYears() {
        var visit = visit();

        USERS.keySet()
                .forEach(user -> visit.forUser(user, HELSINKI).forEach(widget -> {
                    var reply = widget.history().getLast().content();
                    assertThat(reply.replaceAll("\\b20\\d\\d\\b", ""))
                            .as(widget.title())
                            .doesNotContainPattern("\\d");
                }));
    }

    /**
     * Runs every seeded query on the connection of its owner's region, through the same {@link JdbcQueryExecutor} that
     * runs the model's queries.
     */
    @Test
    void seededQueriesReturnRowsInOwnersRegion() {
        var visit = visit();

        USERS.forEach((user, scope) -> {
            var db = new JdbcQueryExecutor(() -> connections.templateFor(scope), pack);
            visit.forUser(user, HELSINKI)
                    .forEach(widget -> assertThat(db.executeQuery(widget.sql()))
                            .as("%s of user %d", widget.title(), user)
                            .isNotEmpty());
        });
    }

    /**
     * A query that reads the clock of the database server would return different rows on different days. The seeded
     * queries must use the fixed date of the bundled dataset instead.
     */
    @Test
    void seededQueriesDoNotReadDatabaseClock() {
        var visit = visit();

        USERS.keySet()
                .forEach(user -> assertThat(visit.forUser(user, HELSINKI))
                        .extracting(Kept::sql)
                        .noneMatch(sql -> sql.contains("CURRENT_")));
    }

    /**
     * The message times of a seeded chat are stored as local date-times on 7 September 2026, the fixed date of the
     * bundled dataset. The user must see the same date and time of day in every time zone.
     */
    @Test
    void seededChatShowsSameLocalTimeInEveryTimeZone() {
        for (var zone : List.of(HELSINKI, ZoneId.of("America/Los_Angeles"), ZoneId.of("Asia/Tokyo"))) {
            assertThat(visit().forUser(1, zone).getFirst().history())
                    .as(zone.getId())
                    .extracting(turn -> turn.time().atZone(zone).toLocalDateTime())
                    .containsExactly(LocalDateTime.of(2026, 9, 7, 9, 11, 20), LocalDateTime.of(2026, 9, 7, 9, 12));
        }
    }

    /**
     * A saved dashboard keeps its order and its chats. Another session still gets the seeded dashboard, and so does
     * another demo user in the same session.
     */
    @Test
    void saveAppliesOnlyToSameSessionAndUser() {
        var visit = visit();
        var seeded = visit.forUser(10, HELSINKI);
        var asked = LocalDateTime.of(2026, 9, 7, 14, 3).atZone(HELSINKI).toInstant();
        var added = new Kept(
                "Late deliveries by carrier",
                "Per carrier.",
                WidgetType.CHART,
                "SELECT carrier FROM shipments",
                "{\"colspan\":2,\"rowspan\":1}",
                List.of(new ChatMessage(ChatMessage.Role.USER, "Late deliveries by carrier", null, asked)));

        visit.save(10, List.of(added, seeded.getLast()));

        assertThat(visit.forUser(10, HELSINKI)).containsExactly(added, seeded.getLast());
        assertThat(visit().forUser(10, HELSINKI)).isEqualTo(seeded);
        assertThat(visit.forUser(9, HELSINKI)).isEqualTo(visit().forUser(9, HELSINKI));
    }

    /** Saving an empty dashboard must not bring back the seeded dashboard. */
    @Test
    void savedEmptyDashboardStaysEmpty() {
        var visit = visit();

        visit.save(10, List.of());

        assertThat(visit.forUser(10, HELSINKI)).isEmpty();
    }

    /** Later changes to the given list or to the chat list of a widget must not change the saved dashboard. */
    @Test
    void saveCopiesDashboardAndChatLists() {
        var visit = visit();
        var chat = new ArrayList<ChatMessage>(
                visit.forUser(10, HELSINKI).getFirst().history());
        var widget = new Kept("Orders", "Orders.", WidgetType.GRID, "SELECT 1", null, chat);
        var dashboard = new ArrayList<>(List.of(widget));

        visit.save(10, dashboard);
        dashboard.clear();
        chat.clear();

        assertThat(visit.forUser(10, HELSINKI))
                .singleElement()
                .satisfies(saved -> assertThat(saved.history()).hasSize(2));
    }
}
