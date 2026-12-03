package com.vaadin.demo.nordicsupply.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import com.vaadin.flow.component.ai.common.AiAttachment;
import com.vaadin.flow.component.ai.common.ChatMessage;
import com.vaadin.flow.component.ai.provider.LlmProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.annotation.Tool;
import reactor.core.publisher.Flux;
import tools.jackson.databind.JsonNode;

/**
 * A chat's provider is the kit's, over a Spring AI client: a restored chat's turns are in its memory before the model
 * is asked anything, and every turn is sent with that chat's turns and no other's. The model is a stub that
 * answers "Done.".
 */
class LlmProvidersTest {

    private final ChatModel model = mock(ChatModel.class);
    private final LlmProviders providers = new LlmProviders(ChatClient.builder(model));
    private final ChatResponse done = new ChatResponse(List.of(new Generation(new AssistantMessage("Done."))));

    @BeforeEach
    void theModelAnswersDone() {
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        when(model.stream(any(Prompt.class))).thenReturn(Flux.just(done));
    }

    private static ChatMessage said(ChatMessage.Role role, String text) {
        return new ChatMessage(role, text, null, null);
    }

    private static List<String> texts(List<? extends Message> messages) {
        return messages.stream().map(Message::getText).toList();
    }

    private static void ask(LlmProvider provider, String question) {
        ask(provider, question, List.of());
    }

    /** Asks with the given tools in the request, as an orchestrator sends its controller's tools. */
    private static void ask(LlmProvider provider, String question, List<LlmProvider.ToolSpec> tools) {
        provider.stream(new LlmProvider.LlmRequest() {
                    @Override
                    public String userMessage() {
                        return question;
                    }

                    @Override
                    public List<AiAttachment> attachments() {
                        return List.of();
                    }

                    @Override
                    public String systemPrompt() {
                        return null;
                    }

                    @Override
                    public List<LlmProvider.ToolSpec> explicitTools() {
                        return tools;
                    }
                })
                .blockLast();
    }

    /** A model that calls {@code findCarrier} first, then answers "Done." to every prompt. */
    private void theModelCallsFindCarrierFirst() {
        var call = new AssistantMessage.ToolCall("call-1", "function", "findCarrier", "{}");
        var calling = new ChatResponse(List.of(new Generation(
                AssistantMessage.builder().content("").toolCalls(List.of(call)).build())));
        when(model.getOptions()).thenReturn(ToolCallingChatOptions.builder().build());
        when(model.stream(any(Prompt.class))).thenReturn(Flux.just(calling), Flux.just(done), Flux.just(done));
    }

    /** The next question is answered in context: the model is sent the restored turns before it, and no other chat's. */
    @Test
    void aQuestionIsSentAfterTheChatsRestoredTurnsAndNoOthers() {
        var widget = providers.forChat(new Carriers());
        widget.setHistory(
                List.of(
                        said(ChatMessage.Role.USER, "Late shipments last month"),
                        said(ChatMessage.Role.ASSISTANT, "TITLE: Late shipments")),
                Map.of());
        providers.forChat(new Carriers()).setHistory(List.of(said(ChatMessage.Role.USER, "Open claims")), Map.of());

        ask(widget, "Only Finland");

        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(model).stream(prompt.capture());
        assertThat(texts(prompt.getValue().getInstructions()))
                .containsExactly("Late shipments last month", "TITLE: Late shipments", "Only Finland");
    }

    /** A chat remembers its own turns: the second question is sent after the first and its answer. */
    @Test
    void aChatRemembersItsOwnTurns() {
        var chat = providers.forChat(new Carriers());
        var other = providers.forChat(new Carriers());

        ask(chat, "Open claims");
        ask(other, "Late shipments");
        ask(chat, "Only Finland");

        var prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(model, times(3)).stream(prompts.capture());
        assertThat(texts(prompts.getValue().getInstructions())).containsExactly("Open claims", "Done.", "Only Finland");
    }

    /**
     * A turn that fails, for a rate limit, the network or a missing key, leaves its question out of the memory: the
     * next question is answered after the restored and answered turns alone, as it would be in the chat saved and
     * restored.
     */
    @Test
    void aFailedTurnsQuestionIsLeftOutAndTheNextIsAnsweredWithoutIt() {
        var chat = providers.forChat(new Carriers());
        chat.setHistory(
                List.of(said(ChatMessage.Role.USER, "Late shipments"), said(ChatMessage.Role.ASSISTANT, "Twelve.")),
                Map.of());
        ask(chat, "Open claims");
        when(model.stream(any(Prompt.class)))
                .thenReturn(Flux.error(new IllegalStateException("429: Rate limit reached")))
                .thenReturn(Flux.just(done));

        assertThatThrownBy(() -> ask(chat, "Group by carrier")).hasMessageContaining("429");
        ask(chat, "Only Finland");

        var prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(model, times(3)).stream(prompts.capture());
        assertThat(texts(prompts.getValue().getInstructions()))
                .containsExactly("Late shipments", "Twelve.", "Open claims", "Done.", "Only Finland");
    }

    /** A chat's reply streams into the chat as the model writes it, as the kit's provider streams by default. */
    @Test
    void aChatsReplyIsStreamed() {
        ask(providers.forChat(new Carriers()), "Open claims");

        verify(model).stream(any(Prompt.class));
        verify(model, never()).call(any(Prompt.class));
    }

    @Test
    void aSingleTurnIsSentAlone() {
        var provider = providers.forSingleTurns();

        ask(provider, "The damaged pallet");
        ask(provider, "The missing cartons");

        var prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(model, times(2)).stream(prompts.capture());
        assertThat(texts(prompts.getValue().getInstructions())).containsExactly("The missing cartons");
    }

    /** A turn that fails leaves nothing behind either: its message is not sent again with the next one. */
    @Test
    void aSingleTurnThatFailsIsNotSentWithTheNext() {
        var provider = providers.forSingleTurns();
        when(model.stream(any(Prompt.class)))
                .thenReturn(Flux.error(new IllegalStateException("429: Rate limit reached")))
                .thenReturn(Flux.just(done));

        assertThatThrownBy(() -> ask(provider, "The damaged pallet")).hasMessageContaining("429");
        ask(provider, "The missing cartons");

        var prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(model, times(2)).stream(prompts.capture());
        assertThat(texts(prompts.getValue().getInstructions())).containsExactly("The missing cartons");
    }

    /**
     * A turn that calls a tool, as the claim form's do through their controller, goes back to the model with its
     * question, the call and the tool's result, and the next message is still sent alone.
     */
    @Test
    void aSingleTurnThatCallsAToolIsSentBackWholeAndTheNextAlone() {
        theModelCallsFindCarrierFirst();
        var provider = providers.forSingleTurns();

        ask(provider, "The damaged pallet", List.of(FIND_CARRIER));
        ask(provider, "The missing cartons", List.of(FIND_CARRIER));

        var prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(model, times(3)).stream(prompts.capture());
        assertThat(prompts.getAllValues().get(1).getInstructions())
                .extracting(Message::getMessageType)
                .containsExactly(MessageType.USER, MessageType.ASSISTANT, MessageType.TOOL);
        assertThat(texts(prompts.getValue().getInstructions())).containsExactly("The missing cartons");
    }

    /**
     * A chat's tools are its client's: the model's call of one goes back to it with the question and the result, and
     * the chat remembers the turn as its question and answer, without the call and the result.
     */
    @Test
    void aChatsToolTurnIsSentBackWholeAndRememberedAsItsQuestionAndAnswer() {
        theModelCallsFindCarrierFirst();
        var chat = providers.forChat(new Carriers());

        ask(chat, "The damaged pallet");
        ask(chat, "Only Finland");

        var prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(model, times(3)).stream(prompts.capture());
        assertThat(prompts.getAllValues().get(1).getInstructions())
                .extracting(Message::getMessageType)
                .containsExactly(MessageType.USER, MessageType.ASSISTANT, MessageType.TOOL);
        assertThat(texts(prompts.getValue().getInstructions()))
                .containsExactly("The damaged pallet", "Done.", "Only Finland");
    }

    /** A tool of a chat's, which its client gives the model. */
    public static class Carriers {

        @Tool(description = "Finds the carrier of a shipment")
        public String findCarrier() {
            return "Posti";
        }
    }

    /** The same tool as a controller has it, sent with each request. */
    private static final LlmProvider.ToolSpec FIND_CARRIER = new LlmProvider.ToolSpec() {
        @Override
        public String getName() {
            return "findCarrier";
        }

        @Override
        public String getDescription() {
            return "Finds the carrier of a shipment";
        }

        @Override
        public String getParametersSchema() {
            return "{\"type\":\"object\",\"properties\":{}}";
        }

        @Override
        public String execute(JsonNode arguments) {
            return "Posti";
        }
    };

    /** A restored conversation, as an orchestrator reconnecting after a session restore passes it, is not sent. */
    @Test
    void aSingleTurnIgnoresARestoredConversation() {
        var provider = providers.forSingleTurns();

        provider.setHistory(List.of(said(ChatMessage.Role.USER, "The damaged pallet")), Map.of());
        ask(provider, "The missing cartons");

        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(model).stream(prompt.capture());
        assertThat(texts(prompt.getValue().getInstructions())).containsExactly("The missing cartons");
    }

    /** The model is shown the kit's window of the memory, the last thirty messages; the message list keeps the rest. */
    @Test
    void aLongChatIsRememberedByTheMemorysWindow() {
        var history = IntStream.rangeClosed(1, 40)
                .mapToObj(i -> said(i % 2 == 1 ? ChatMessage.Role.USER : ChatMessage.Role.ASSISTANT, "message " + i))
                .toList();
        var chat = providers.forChat(new Carriers());
        chat.setHistory(history, Map.of());

        ask(chat, "message 41");

        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(model).stream(prompt.capture());
        assertThat(texts(prompt.getValue().getInstructions()))
                .containsExactlyElementsOf(IntStream.rangeClosed(11, 41)
                        .mapToObj(i -> "message " + i)
                        .toList());
    }
}
