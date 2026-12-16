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
 * An {@link LlmProvider} that replaces the model in the UI tests. For every request, it calls the given tools in order
 * and then returns the same reply.
 */
public class ScriptedProvider implements LlmProvider {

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

    public List<ChatMessage> history() {
        return history;
    }

    public List<LlmRequest> requests() {
        return requests;
    }
}
