package com.vaadin.demo.nordicsupply.ui.components;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.messages.MessageInput;
import com.vaadin.flow.component.messages.MessageList;
import com.vaadin.flow.component.messages.MessageListI18n;
import com.vaadin.flow.component.messages.MessageListItem;
import com.vaadin.flow.component.messages.MessageListItemVariant;
import com.vaadin.flow.component.messages.MessageListTypingIndicatorType;
import com.vaadin.flow.component.messages.MessageListVariant;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;

/**
 * The chat components of an {@link InsightWidget}: an intro text, a message list and a message input.
 * <p>
 * The panel only creates and configures the components. The widget passes the message list and the message input to
 * its {@code AiOrchestrator} with {@code withMessageList} and {@code withInput}. The orchestrator then sends each
 * submitted message to the model and adds the user's messages and the model's responses to the list. The Dashboard
 * view adds the three components to the chat popover of the selected widget.
 */
public class ChatPanel extends VerticalLayout {

    /** The description of the widget, shown above the messages. While it is empty, the CSS shows "New widget". */
    private final Span intro = new Span();

    private final MessageList messageList = new MessageList() {
        @Override
        public void addItem(MessageListItem item) {
            var fromAssistant = InsightWidget.ASSISTANT_NAME.equals(item.getUserName());
            item.addThemeVariants(fromAssistant ? MessageListItemVariant.FULL_WIDTH : MessageListItemVariant.SELF);
            super.addItem(item);
        }
    };
    private final MessageInput messageInput = new MessageInput();

    public ChatPanel() {
        addClassName("chat-panel");
        intro.addClassName("chat-intro");
        messageList.setMarkdown(true);
        messageList.setSizeFull();
        messageList.addThemeVariants(MessageListVariant.BUBBLE, MessageListVariant.ONE_TO_ONE);
        messageList.setTypingIndicatorType(MessageListTypingIndicatorType.MINIMAL);
        messageList.setI18n(new MessageListI18n().setTypingIndicatorText("working..."));
        messageInput.getElement().setAttribute("autofocus", "");
        setPadding(false);
        setSpacing(false);
        setSizeFull();
        add(intro, messageList, messageInput);
        expand(messageList);
    }

    /** Sets the intro text above the messages. */
    public void setIntro(String text) {
        intro.setText(text);
    }

    public Span intro() {
        return intro;
    }

    /** Returns the list to which the orchestrator adds the user's messages and the model's responses. */
    public MessageList messageList() {
        return messageList;
    }

    /** Returns the input whose submitted messages the orchestrator sends to the model. */
    public MessageInput messageInput() {
        return messageInput;
    }
}
