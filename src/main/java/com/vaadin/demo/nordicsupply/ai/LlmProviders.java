package com.vaadin.demo.nordicsupply.ai;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import com.vaadin.flow.component.ai.common.AiAttachment;
import com.vaadin.flow.component.ai.common.ChatMessage;
import com.vaadin.flow.component.ai.provider.LlmProvider;
import com.vaadin.flow.component.ai.provider.SpringAiLlmProvider;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.MemoryAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

/**
 * Creates the {@link LlmProvider}s that connect the orchestrators of Vaadin's AI components to the model. Every
 * provider is a {@link SpringAiLlmProvider} that uses a Spring AI {@link ChatClient}.
 * <p>
 * The clients come from Spring AI's auto-configured {@link ChatClient.Builder}. The model, its options and the
 * tool-call limits are therefore set in {@code application.properties}. {@code new SpringAiLlmProvider(chatModel)}
 * would be shorter, but it creates its own client, and that client does not get this configuration.
 * <p>
 * By default, a {@link SpringAiLlmProvider} keeps the last 30 messages of the conversation in its own chat memory and
 * sends them to the model with every request. An orchestrator restores a saved conversation into that chat memory with
 * {@code AiOrchestrator.Builder.withHistory}.
 */
@Component
public class LlmProviders {

    private final ChatClient.Builder clients;

    public LlmProviders(ChatClient.Builder clients) {
        this.clients = clients;
    }

    /**
     * Creates a provider that keeps the conversation history. When a request fails, its user message is removed from
     * the history (see {@link ChatProvider}).
     *
     * @param tools the object whose {@code @Tool} methods the model can call
     */
    public LlmProvider forChat(Object tools) {
        return new ChatProvider(clients.clone().defaultTools(tools).build());
    }

    /**
     * Creates a provider without conversation history. The model sees each message on its own.
     * <p>
     * {@link SpringAiLlmProvider} has no setting that turns its chat memory off. It leaves its chat memory out only
     * when the client already has a {@link MemoryAdvisor}. This client therefore gets {@link NoMemory}, a memory
     * advisor that stores nothing.
     */
    public LlmProvider forSingleTurns() {
        return new SpringAiLlmProvider(
                clients.clone().defaultAdvisors(new NoMemory()).build());
    }

    /**
     * A {@link SpringAiLlmProvider} that removes the user message of a failed request from the chat memory.
     * <p>
     * {@link SpringAiLlmProvider} writes the user message to its chat memory before it calls the model. When the
     * request then fails, the message stays in the chat memory, and the model would answer it again with the next
     * request. This class keeps its own list of the messages of all requests that got a response. When a request fails,
     * it resets the chat memory to that list.
     */
    private static final class ChatProvider extends SpringAiLlmProvider {

        private final transient List<ChatMessage> answered = new CopyOnWriteArrayList<>();

        ChatProvider(ChatClient client) {
            super(client);
        }

        @Override
        public void setHistory(List<ChatMessage> history, Map<String, List<AiAttachment>> attachmentsByMessageId) {
            answered.clear();
            answered.addAll(history);
            super.setHistory(history, attachmentsByMessageId);
        }

        @Override
        public Flux<String> stream(LlmRequest request) {
            var reply = new StringBuilder();
            return super.stream(request)
                    .doOnNext(reply::append)
                    .doOnComplete(() -> {
                        answered.add(new ChatMessage(ChatMessage.Role.USER, request.userMessage(), null, null));
                        answered.add(new ChatMessage(ChatMessage.Role.ASSISTANT, reply.toString(), null, null));
                    })
                    .doOnError(error -> super.setHistory(List.copyOf(answered), Map.of()));
        }
    }

    /**
     * A memory advisor that stores nothing and passes every request on unchanged (see {@link #forSingleTurns}).
     * <p>
     * The advisor has Spring AI's default order for chat memory, which places it outside the tool-call loop. The order
     * matters, because Spring AI turns off the loop's own message history when a memory advisor is ordered after the
     * loop.
     */
    private static final class NoMemory implements CallAdvisor, StreamAdvisor, MemoryAdvisor {

        @Override
        public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
            return chain.nextCall(request);
        }

        @Override
        public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
            return chain.nextStream(request);
        }

        @Override
        public String getName() {
            return NoMemory.class.getSimpleName();
        }

        @Override
        public int getOrder() {
            return DEFAULT_CHAT_MEMORY_PRECEDENCE_ORDER;
        }
    }
}
