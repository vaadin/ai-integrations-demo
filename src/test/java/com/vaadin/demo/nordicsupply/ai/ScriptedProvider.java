package com.vaadin.demo.nordicsupply.ai;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.vaadin.flow.component.ai.common.AiAttachment;
import com.vaadin.flow.component.ai.common.ChatMessage;
import com.vaadin.flow.component.ai.provider.LlmProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;

/**
 * A model for the UI tests: it calls the tools it is given, in order, as a model would during a turn, answers every
 * prompt with the same reply, a text or a flux the test drives, and keeps the requests it was sent. A tool is one of
 * a controller's, or a {@code @Tool} method of an object given to {@link #withTools}, as a chat client's tools are,
 * called through Spring AI's own callback for it.
 */
public class ScriptedProvider implements LlmProvider {

    /** A tool the model calls, and its arguments as JSON. */
    public record ToolCall(String name, String arguments) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Flux<String> reply;
    private final List<ToolCall> calls;
    private final List<LlmRequest> requests = new ArrayList<>();
    private ToolCallback[] tools = new ToolCallback[0];
    private List<ChatMessage> history = List.of();

    public ScriptedProvider(String reply, ToolCall... calls) {
        this(Flux.just(reply), calls);
    }

    /** A model whose reply the test drives: a flux that answers, waits or fails as the test says. */
    public ScriptedProvider(Flux<String> reply, ToolCall... calls) {
        this.reply = reply;
        this.calls = List.of(calls);
    }

    @Override
    public Flux<String> stream(LlmRequest request) {
        requests.add(request);
        for (var call : calls) {
            request.explicitTools().stream()
                    .filter(candidate -> candidate.getName().equals(call.name()))
                    .findFirst()
                    .ifPresentOrElse(
                            tool -> tool.execute(JSON.readTree(call.arguments())),
                            () -> annotatedTool(call.name()).call(call.arguments()));
        }
        return reply;
    }

    /**
     * Gives the model the {@code @Tool} methods of the given objects, as a chat client's default tools are given.
     *
     * @return this model
     */
    public ScriptedProvider withTools(Object... toolObjects) {
        tools = MethodToolCallbackProvider.builder()
                .toolObjects(toolObjects)
                .build()
                .getToolCallbacks();
        return this;
    }

    private ToolCallback annotatedTool(String name) {
        return Arrays.stream(tools)
                .filter(callback -> callback.getToolDefinition().name().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("no tool " + name));
    }

    @Override
    public void setHistory(List<ChatMessage> history, Map<String, List<AiAttachment>> attachmentsByMessageId) {
        this.history = List.copyOf(history);
    }

    /** The chat an orchestrator restored into the model's memory; empty when none was. */
    public List<ChatMessage> history() {
        return history;
    }

    /** The requests the orchestrator sent, oldest first. */
    public List<LlmRequest> requests() {
        return requests;
    }
}
