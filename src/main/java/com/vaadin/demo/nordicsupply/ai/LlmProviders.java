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
 * Where the application meets the model: an {@link LlmProvider} for every orchestrator, built on a Spring AI
 * {@link ChatClient}. The client comes from Spring AI's auto-configured builder, so the model, its options and the
 * tool-call limits are set in {@code application.properties}, and the {@code local} profile can point it at an
 * OpenAI-compatible server. {@code new SpringAiLlmProvider(chatModel)} would be shorter, but builds a client of its
 * own that those properties do not reach.
 * <p>
 * The kit's provider keeps the model's memory of a chat, the last thirty messages, and an orchestrator restores a saved
 * chat into it with {@code withHistory}. A chat that goes on, such as a widget's, gets that memory from
 * {@link #forChat}; a form filled from one message after another has no such chat, and {@link #forSingleTurns} gives
 * it a client with a memory that keeps nothing.
 */
@Component
public class LlmProviders {

    private final ChatClient.Builder clients;

    public LlmProviders(ChatClient.Builder clients) {
        this.clients = clients;
    }

    /**
     * A provider for a chat that goes on: the model remembers the chat's turns, and those of a saved chat once it is
     * restored with {@code AiOrchestrator.Builder.withHistory}. The memory keeps what the chat shows as answered: the
     * question of a turn that fails is dropped, so that the next question is not answered with it too. The reply
     * streams into the chat as the model writes it, as the kit's provider does by default.
     *
     * @param tools the object whose {@code @Tool} methods the model may call during the chat's turns
     * @return a provider with a memory of its own
     */
    public LlmProvider forChat(Object tools) {
        return new ChatProvider(clients.clone().defaultTools(tools).build());
    }

    /**
     * A provider whose every turn stands alone, with no memory of the turns before it: for a form filled from one
     * message after another, where an earlier message would only be sent again and read into the next.
     * <p>
     * The kit's provider keeps a memory of its own unless the client has a memory advisor, so this client has one,
     * {@link NoMemory}, which keeps nothing: neither an answered turn nor the question of one that failed reaches the
     * next.
     *
     * @return a provider that sends every message alone
     */
    public LlmProvider forSingleTurns() {
        return new SpringAiLlmProvider(
                clients.clone().defaultAdvisors(new NoMemory()).build());
    }

    /**
     * The kit's provider over a chat's client. The kit writes a question to its memory before the model is called, so
     * a turn that fails for a rate limit, the network or a missing key would leave its question behind, and the model
     * would answer it again with the next one. This provider keeps the answered turns aside and gives them back to the
     * memory when a turn fails, as the chat's saved history leaves the failed one out too.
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
     * A chat memory that keeps nothing: it passes each request on as it comes. It has Spring AI's order for chat
     * memory, outside the tool-call loop, so the loop still sends the model the turn's tool calls and their results;
     * Spring AI turns the loop's own history off for a memory advisor ordered after the loop.
     * <p>
     * This one exists only for the demo's claim form, which wants no memory at all: the
     * kit's provider has no setting for that, and leaves its memory out only when the client has a memory advisor.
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
