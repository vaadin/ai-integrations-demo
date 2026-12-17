package com.vaadin.demo.nordicsupply.session;

import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.vaadin.flow.component.ai.common.ChatMessage;
import com.vaadin.flow.spring.annotation.VaadinSessionScope;
import org.springframework.stereotype.Component;

import com.vaadin.demo.nordicsupply.data.SavedWidgetRepository;
import com.vaadin.demo.nordicsupply.domain.SavedWidget;
import com.vaadin.demo.nordicsupply.domain.WidgetType;

/**
 * Stores the dashboards of one Vaadin session. For each demo user, it returns the seeded dashboard from the database
 * until the user saves a dashboard in this session.
 * <p>
 * Saved dashboards are kept in the session and not in the database, because everyone who opens the demo selects from
 * the same four demo users. A dashboard saved in the database would be shown to everyone else, and its chat messages
 * would be passed to their model as conversation history.
 */
@Component
@VaadinSessionScope
public class SavedDashboards {

    public record Kept(
            String title,
            String description,
            WidgetType type,
            String sql,
            String stateJson,
            List<ChatMessage> history) {

        public Kept {
            history = List.copyOf(history);
        }
    }

    private final SavedWidgetRepository seeds;

    private final Map<Integer, List<Kept>> saved = new HashMap<>();

    public SavedDashboards(SavedWidgetRepository seeds) {
        this.seeds = seeds;
    }

    public List<Kept> forUser(int userId, ZoneId zone) {
        var own = saved.get(userId);
        return own != null ? own : seeded(userId, zone);
    }

    public void save(int userId, List<Kept> dashboard) {
        saved.put(userId, List.copyOf(dashboard));
    }

    private List<Kept> seeded(int userId, ZoneId zone) {
        return seeds.findByUserIdOrderByPositionAscIdAsc(userId).stream()
                .map(widget -> kept(widget, zone))
                .toList();
    }

    private static Kept kept(SavedWidget widget, ZoneId zone) {
        var history = widget.getMessages().stream()
                .map(turn -> new ChatMessage(
                        turn.getRole(),
                        turn.getContent(),
                        null,
                        turn.getSentAt().atZone(zone).toInstant()))
                .toList();
        return new Kept(
                widget.getTitle(),
                widget.getDescription(),
                widget.getWidgetType(),
                widget.getQuerySql(),
                widget.getStateJson(),
                history);
    }
}
