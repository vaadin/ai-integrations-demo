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
 * An {@link LlmProvider} that replaces the model in the UI tests. For every request, it calls the given tools in
 * order, like a model that calls tools during a request, and then returns the same reply. The reply is a fixed text
 * or a {@link Flux} that the test controls. The provider also keeps the requests that it received.
 * <p>
 * A tool call first looks for the tool in the request, where a controller's tools are. Otherwise it uses a
 * {@code @Tool} method of an object that was passed to {@link #withTools}, and calls it through Spring AI's
 * {@link ToolCallback}, like a chat client does with its default tools.
 */
public class ScriptedProvider implements LlmProvider {

    /** A tool call that the provider makes: the tool's name and its arguments as JSON. */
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

    /** Creates a provider whose reply the test controls. The {@link Flux} can emit text, wait or fail. */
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
     * Registers the {@code @Tool} methods of the given objects, like the default tools of a chat client.
     *
     * @return this provider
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

    /** Returns the conversation history that an orchestrator restored. Empty when it restored none. */
    public List<ChatMessage> history() {
        return history;
    }

    /** Returns the requests that the orchestrator sent, oldest first. */
    public List<LlmRequest> requests() {
        return requests;
    }
}
