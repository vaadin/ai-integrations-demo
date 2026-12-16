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
 * its {@code AiOrchestrator} with {@code withMessageList} and {@code withInput}.
 */
public class ChatPanel extends VerticalLayout {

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

    public void setIntro(String text) {
        intro.setText(text);
    }

    public Span intro() {
        return intro;
    }

    public MessageList messageList() {
        return messageList;
    }

    public MessageInput messageInput() {
        return messageInput;
    }
}
