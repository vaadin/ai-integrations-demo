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
 * Writes the AI requests of one orchestrator to the activity log. The code calls an AI request a "turn" (see
 * {@link com.vaadin.demo.nordicsupply.ai.budget.AiBudget}). A view passes its orchestrator hooks through this class,
 * so the view itself needs no logging code:
 * <ul>
 * <li>The request listener records the prompt when the request starts.</li>
 * <li>The response listener records how the request ended: the response or the failure, the finish reason and the
 * token usage.</li>
 * <li>A change listener on the view's controller records what the model proposed, for example the query of a
 * grid.</li>
 * <li>The wrapper around the request interceptor records a rejected prompt. The orchestrator does not call the
 * listeners for a prompt that the interceptor rejects.</li>
 * </ul>
 * Only one request runs at a time, because the orchestrator ignores a prompt while another request is in progress.
 * The request listener runs on the Vaadin request thread. At the end of a request, the orchestrator runs one
 * {@code UI.access} task with the session locked. The task first calls the {@code onResponse} method of the
 * controller, which calls the change listener, and then the response listener. When the UI is already detached, the
 * orchestrator calls only the response listener, without the session lock.
 */
public class TurnLog {

    /**
     * Number of characters that the log keeps of a rejected prompt. It is the default maximum length of a question.
     * A rejected prompt can be much longer, because prompts over the maximum length are rejected.
     */
    private static final int KEPT_OF_A_REFUSED_PROMPT = 500;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ActivityLog log;
    private final ActivityLog.Author author;
    private final ActivityView view;

    /** Id of the activity log row of the latest request. {@link #proposed} adds the model's proposal to that row. */
    private volatile Long turn;

    /**
     * Whether the latest request has started and not yet ended. When the interceptor throws, the orchestrator calls
     * the response listener although the request never started. {@link #ended} ignores such a call.
     */
    private volatile boolean underWay;

    /** The chart controller that {@link #watch(ChartAiController)} registered, or {@code null}. */
    private ChartAiController chart;

    /** The state of that chart when the latest request started. It is used to find what the request changed. */
    private ChartReading chartAsAsked = ChartReading.NONE;

    public TurnLog(ActivityLog log, ActivityLog.Author author, ActivityView view) {
        this.log = log;
        this.author = author;
        this.view = view;
    }

    /**
     * Records the prompt of a request that starts, with the names of its attachments and the view's description of
     * what the model can read. Also stores the state of a watched chart before the request changes it. Use it as the
     * listener for {@code AiOrchestrator.Builder.withRequestListener}.
     */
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

    /**
     * Wraps the view's own request listener for {@code AiOrchestrator.Builder.withRequestListener}. The returned
     * listener records the prompt and then calls {@code next}.
     */
    public RequestListener asking(RequestListener next) {
        return event -> {
            asked(event);
            next.onRequest(event);
        };
    }

    /**
     * Wraps the view's own response listener for {@code AiOrchestrator.Builder.withResponseListener}. The returned
     * listener records how the request ended and then calls {@code next}.
     */
    public ResponseListener ending(ResponseListener next) {
        return event -> {
            ended(event);
            next.onResponse(event);
        };
    }

    /**
     * Wraps the view's request interceptor for {@code AiOrchestrator.Builder.withRequestInterceptor}. The returned
     * interceptor runs {@code rules}. When they reject the prompt, it records the first 500 characters of the prompt
     * and the rejection message that the chat shows.
     * <p>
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

    /** Records the query that the model proposed for a grid, each time a request changes the grid's state. */
    public void watch(GridAiController controller) {
        controller.addStateChangeListener(state -> proposed(state.query()));
    }

    /**
     * Records what a request changed in a chart: the chart's queries, the configuration that the model set, or both.
     * The configuration contains no data values. When a request changes neither, nothing is recorded and the log
     * keeps the model's response for that request.
     */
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
     * Records the content of a form after a request changed it. {@code form} returns that content as text. The form
     * controller reports every changed field after the request has ended, and each report records the whole form.
     */
    public void watch(FormAiController controller, SerializableSupplier<String> form) {
        controller.addFieldValueChangeListener(event -> proposed(form.get()));
    }

    /** Records that the user accepted a result of the AI. {@code what} describes the result. */
    public void applied(String what) {
        log.applied(author, view, what);
    }

    /**
     * Records the response of the latest request, or the class name of its error. The error message is not recorded,
     * because a provider's message can contain account details.
     */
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

    /** Records what the model proposed in the latest request. Does nothing before the first request. */
    void proposed(String proposal) {
        var latest = turn;
        if (latest != null) {
            log.proposed(latest, proposal);
        }
    }

    /** Records a rejected prompt and the rejection message. */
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

    /**
     * The parts of a chart's state that the model can read with the chart tools: the queries, and the configuration
     * that the model set. The series and categories that the chart builds from the rows are not part of it. A chart
     * that shows nothing yet has no queries and a configuration in which nothing is set.
     */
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

        /**
         * Returns what differs from an earlier reading: the queries, the changed settings as indented JSON, or both.
         * Returns an empty string when nothing differs.
         */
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

        /**
         * Returns the settings of {@code after} that differ from {@code before}, as nested JSON. The model sends
         * settings in the same form, and the chart merges them into its configuration. A setting with the value that
         * it has in {@code unset} is left out, because the model did not set it.
         */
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
