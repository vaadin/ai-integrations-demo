package com.vaadin.demo.nordicsupply.ai;

import java.util.ArrayList;
import java.util.stream.Collectors;

import com.vaadin.flow.component.ai.chart.ChartAiController;
import com.vaadin.flow.component.ai.chart.ChartState;
import com.vaadin.flow.component.ai.common.AiAttachment;
import com.vaadin.flow.component.ai.form.FormAiController;
import com.vaadin.flow.component.ai.grid.GridAiController;
import com.vaadin.flow.component.ai.orchestrator.RequestInterceptor;
import com.vaadin.flow.component.ai.orchestrator.RequestListener;
import com.vaadin.flow.component.ai.orchestrator.ResponseListener;
import com.vaadin.flow.component.ai.provider.ResponseMetadata;
import com.vaadin.flow.component.charts.model.Configuration;
import com.vaadin.flow.component.charts.util.ChartSerialization;
import com.vaadin.flow.function.SerializableSupplier;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.vaadin.demo.nordicsupply.data.ActivityLog;
import com.vaadin.demo.nordicsupply.domain.ActivityView;

/**
 * Writes the AI requests of one orchestrator to the activity log. A view passes its request listener, response
 * listener and request interceptor through this class. The orchestrator does not call the listeners for a prompt
 * that the interceptor rejects, so the wrapper around the interceptor records it.
 * <p>
 * The request listener runs on the Vaadin request thread. At the end of a request, the orchestrator runs one
 * {@code UI.access} task with the session locked. The task first calls the {@code onResponse} method of the
 * controller, which calls the change listener, and then the response listener. When the UI is already detached, the
 * orchestrator calls only the response listener, without the session lock.
 */
public class TurnLog {

    private static final int KEPT_OF_A_REFUSED_PROMPT = 500;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ActivityLog log;
    private final ActivityLog.Author author;
    private final ActivityView view;

    private volatile Long turn;

    /**
     * When the interceptor throws, the orchestrator calls the response listener although the request never started.
     * {@link #ended} ignores such a call.
     */
    private volatile boolean underWay;

    private ChartAiController chart;

    private ChartReading chartAsAsked = ChartReading.NONE;

    public TurnLog(ActivityLog log, ActivityLog.Author author, ActivityView view) {
        this.log = log;
        this.author = author;
        this.view = view;
    }

    public void asked(RequestListener.RequestEvent event) {
        var prompt = event.getUserMessage();
        if (!event.getAttachments().isEmpty()) {
            prompt += "\n\nAttached: "
                    + event.getAttachments().stream().map(AiAttachment::name).collect(Collectors.joining(", "));
        }
        if (chart != null) {
            chartAsAsked = ChartReading.of(chart.getState());
        }
        turn = log.asked(author, view, prompt, view.modelCouldSee());
        underWay = true;
    }

    public RequestListener asking(RequestListener next) {
        return event -> {
            asked(event);
            next.onRequest(event);
        };
    }

    public ResponseListener ending(ResponseListener next) {
        return event -> {
            ended(event);
            next.onResponse(event);
        };
    }

    /**
     * The interceptor event also allows the rules to postpone their decision. A rejection that comes after
     * {@code rules} has returned is not recorded. The demo's rules always decide immediately.
     */
    public RequestInterceptor refusing(RequestInterceptor rules) {
        return event -> {
            rules.intercept(event);
            if (event.isRejected()) {
                refused(kept(event.getUserMessage()), event.getRejectionMessage());
            }
        };
    }

    public void watch(GridAiController controller) {
        controller.addStateChangeListener(state -> proposed(state.query()));
    }

    public void watch(ChartAiController controller) {
        chart = controller;
        controller.addStateChangeListener(state -> {
            var changed = ChartReading.of(state).changedSince(chartAsAsked);
            if (!changed.isEmpty()) {
                proposed(changed);
            }
        });
    }

    /**
     * The form controller reports every changed field after the request has ended, and each report records the whole
     * form.
     */
    public void watch(FormAiController controller, SerializableSupplier<String> form) {
        controller.addFieldValueChangeListener(event -> proposed(form.get()));
    }

    public void applied(String what) {
        log.applied(author, view, what);
    }

    /** The error message is not recorded, because a provider's message can contain account details. */
    void ended(ResponseListener.ResponseEvent event) {
        if (!underWay) {
            return;
        }
        underWay = false;
        var metadata = event.getMetadata();
        var usage = metadata.map(ResponseMetadata::tokenUsage);
        log.ended(
                turn,
                event.getError()
                        .map(error -> "Failed: " + error.getClass().getSimpleName())
                        .orElse(event.getResponse()),
                metadata.map(ResponseMetadata::finishReason).orElse(null),
                usage.map(ResponseMetadata.TokenUsage::inputTokens).orElse(null),
                usage.map(ResponseMetadata.TokenUsage::outputTokens).orElse(null));
    }

    void proposed(String proposal) {
        var latest = turn;
        if (latest != null) {
            log.proposed(latest, proposal);
        }
    }

    void refused(String prompt, String rule) {
        log.refused(author, view, prompt, rule);
    }

    private static String kept(String prompt) {
        if (prompt.codePointCount(0, prompt.length()) <= KEPT_OF_A_REFUSED_PROMPT) {
            return prompt;
        }
        var kept = prompt.codePoints().limit(KEPT_OF_A_REFUSED_PROMPT).toArray();
        return new String(kept, 0, kept.length) + "…";
    }

    private record ChartReading(String queries, JsonNode configuration) {

        static final ChartReading NONE = new ChartReading("", json(unset()));

        /** Creates a configuration in which nothing is set. It has only the x axis and y axis that every chart has. */
        private static Configuration unset() {
            var configuration = new Configuration();
            configuration.getxAxis();
            configuration.getyAxis();
            return configuration;
        }

        static ChartReading of(ChartState state) {
            return state == null
                    ? NONE
                    : new ChartReading(String.join("\n\n", state.queries()), json(state.llmConfiguration()));
        }

        String changedSince(ChartReading before) {
            var changed = new ArrayList<String>();
            if (!queries.equals(before.queries)) {
                changed.add(queries);
            }
            var settings = changed(configuration, before.configuration, NONE.configuration);
            if (!settings.isEmpty()) {
                changed.add(settings.toPrettyString());
            }
            return String.join("\n\n", changed);
        }

        /** A setting with the value that it has in {@code unset} is left out, because the model did not set it. */
        private static ObjectNode changed(JsonNode after, JsonNode before, JsonNode unset) {
            var changed = JSON.createObjectNode();
            for (var setting : after.properties()) {
                var name = setting.getKey();
                var value = setting.getValue();
                if (value.equals(before.get(name)) || value.equals(unset.get(name))) {
                    continue;
                }
                if (value.isObject()
                        && (before.path(name).isObject() || unset.path(name).isObject())) {
                    var inner = changed(value, before.path(name), unset.path(name));
                    if (!inner.isEmpty()) {
                        changed.set(name, inner);
                    }
                } else {
                    changed.set(name, value);
                }
            }
            return changed;
        }

        private static JsonNode json(Configuration configuration) {
            return JSON.readTree(ChartSerialization.toJSON(configuration));
        }
    }
}
