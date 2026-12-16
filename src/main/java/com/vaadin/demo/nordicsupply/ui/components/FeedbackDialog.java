package com.vaadin.demo.nordicsupply.ui.components;

import java.util.concurrent.Executor;

import com.vaadin.flow.component.Text;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.AnchorTarget;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.textfield.Autocomplete;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.function.SerializableConsumer;
import com.vaadin.flow.server.VaadinServletRequest;

import com.vaadin.demo.nordicsupply.ai.budget.Caller;
import com.vaadin.demo.nordicsupply.feedback.FeedbackLimit;
import com.vaadin.demo.nordicsupply.feedback.FeedbackNotSentException;
import com.vaadin.demo.nordicsupply.feedback.SlackFeedback;
import com.vaadin.demo.nordicsupply.session.CurrentUser;
import com.vaadin.demo.nordicsupply.session.Visit;

public class FeedbackDialog extends Dialog {

    private static final int MAX_FEEDBACK_LENGTH = 2000;
    // SMTP allows no longer address.
    private static final int MAX_EMAIL_LENGTH = 254;

    private final ValidatableTextArea feedbackField = new ValidatableTextArea();
    private final EmailField emailField = new EmailField("Email");
    private final Div sendError = new Div();
    private final Button closeButton = new Button("Close", event -> close());
    private final Button sendButton = new Button("Send");

    private final SlackFeedback slackFeedback;
    private final FeedbackLimit feedbackLimit;
    private final Visit visit;
    private final CurrentUser currentUser;
    private final Executor executor;

    private String startPage;
    private boolean lastSendFailed;

    public FeedbackDialog(
            SlackFeedback slackFeedback, FeedbackLimit feedbackLimit, Visit visit, CurrentUser currentUser) {
        this(slackFeedback, feedbackLimit, visit, currentUser, Thread::startVirtualThread);
    }

    /** Creates a dialog that sends on the given executor. Tests use it to control when a send runs. */
    FeedbackDialog(
            SlackFeedback slackFeedback,
            FeedbackLimit feedbackLimit,
            Visit visit,
            CurrentUser currentUser,
            Executor executor) {
        this.slackFeedback = slackFeedback;
        this.feedbackLimit = feedbackLimit;
        this.visit = visit;
        this.currentUser = currentUser;
        this.executor = executor;
        addClassName("feedback");
        setHeaderTitle("Give Feedback");
        setWidth("32rem");
        // The height is fixed, so that the dialog and its buttons do not move while the text grows.
        setHeight("36rem");

        var intro = new Paragraph(
                "Tell the Vaadin team behind this demo what works, what does not, or what you would like.");

        feedbackField.setLabel("Feedback");
        feedbackField.setRequired(true);
        feedbackField.setMaxLength(MAX_FEEDBACK_LENGTH);
        feedbackField.setI18n(new TextArea.TextAreaI18n()
                .setRequiredErrorMessage("Write your feedback first")
                .setMaxLengthErrorMessage("At most " + MAX_FEEDBACK_LENGTH + " characters"));
        feedbackField.setWidthFull();
        // The dialog moves the focus to a field with autofocus each time it opens.
        feedbackField.setAutofocus(true);
        feedbackField.setValueChangeMode(ValueChangeMode.EAGER);
        feedbackField.setHelperText(counterText(""));
        feedbackField.addValueChangeListener(event -> {
            feedbackField.setHelperText(counterText(event.getValue()));
            sendError.setVisible(false);
            var writingStarts =
                    event.getOldValue().isEmpty() && !event.getValue().isEmpty();
            if (writingStarts) {
                startPage = currentPage();
            }
        });

        emailField.setMaxLength(MAX_EMAIL_LENGTH);
        emailField.setI18n(new EmailField.EmailFieldI18n()
                .setPatternErrorMessage("Enter a valid email address")
                .setMaxLengthErrorMessage("At most " + MAX_EMAIL_LENGTH + " characters"));
        emailField.setHelperText("Optional. Add it if the team may write to you about your feedback.");
        emailField.setAutocomplete(Autocomplete.EMAIL);
        emailField.setWidthFull();

        var notice = new Paragraph("The team receives your feedback, your email if you give one, the page where you"
                + " started writing, and the demo user you are signed in as.");
        notice.addClassName("notice");
        sendError.addClassName("send-error");
        sendError.getElement().setAttribute("role", "alert");
        sendError.setVisible(false);
        add(intro, feedbackField, emailField, notice, sendError);

        closeButton.addThemeVariants(ButtonVariant.TERTIARY);
        sendButton.addThemeVariants(ButtonVariant.PRIMARY);
        sendButton.setDisableOnClick(true);
        sendButton.addClickListener(event -> send());
        getFooter().add(closeButton, sendButton);

        addOpenedChangeListener(event -> {
            if (event.isOpened()) {
                sendError.setVisible(false);
                lastSendFailed = false;
                // This clears an old required error, but not the error on a text over the limit.
                if (feedbackField.isEmpty()) {
                    feedbackField.setInvalid(false);
                }
            }
        });
    }

    private static String counterText(String text) {
        // The counter uses UTF-16 units, as the field's own length check does. The setMaxLength Javadoc says code
        // points, which is wrong.
        var counter = text.length() + "/" + MAX_FEEDBACK_LENGTH;
        // The browser cuts off a longer pasted text without a message.
        return text.length() == MAX_FEEDBACK_LENGTH ? counter + ". More text is not added." : counter;
    }

    /** Returns the host of the current request, without the scheme, followed by the route of the current view. */
    private static String currentPage() {
        var route = "/" + UI.getCurrent().getActiveViewLocation().getPath();
        var request = VaadinServletRequest.getCurrent();
        if (request == null) {
            return route;
        }
        // server.forward-headers-strategy=native makes Tomcat read the host and port from a trusted proxy's headers.
        var port = request.getServerPort();
        var host = port == 80 || port == 443 ? request.getServerName() : request.getServerName() + ":" + port;
        return host + route;
    }

    private void send() {
        if (!validateAndAdmit()) {
            // setDisableOnClick disabled the button before this listener ran.
            sendButton.setEnabled(true);
            return;
        }
        // The background thread has no current UI, session or request, so this method reads everything first.
        var text = feedbackField.getValue().strip();
        var email = emailField.isEmpty() ? null : emailField.getValue();
        var page = startPage;
        var demoUser = currentUser.get();
        SerializableConsumer<Boolean> showOutcome = UI.getCurrent().accessLater(this::showOutcome, () -> {
            // The detach handler is empty. With null, accessLater throws UIDetachedException on a closed page.
        });
        setSending(true);
        executor.execute(() -> {
            var sent = false;
            try {
                slackFeedback.send(text, email, page, demoUser);
                sent = true;
            } catch (FeedbackNotSentException e) {
                // SlackFeedback has logged the reason.
            } finally {
                // This also runs after an unexpected exception, so that the dialog is unlocked.
                showOutcome.accept(sent);
            }
        });
    }

    private boolean validateAndAdmit() {
        sendError.setVisible(false);
        if (feedbackField.getValue().isBlank()) {
            // The required check counts spaces as text.
            feedbackField.clear();
            // clear() does not validate a field that was already empty.
            feedbackField.validate();
        }
        // Flow validates the fields on the server, so a modified client cannot skip the checks.
        if (feedbackField.isInvalid()) {
            feedbackField.focus();
            return false;
        }
        if (emailField.isInvalid()) {
            emailField.focus();
            return false;
        }
        if (!feedbackLimit.admit(Caller.current(visit.id()))) {
            showErrorWithIssueLink(
                    "Too much feedback was sent from your network in the last hour. Try again later, or");
            return false;
        }
        return true;
    }

    private void showErrorWithIssueLink(String textBeforeLink) {
        sendError.removeAll();
        sendError.add(
                new Text(textBeforeLink + " "),
                new Anchor(
                        "https://github.com/vaadin/ai-integrations-demo/issues",
                        "open an issue on GitHub",
                        AnchorTarget.BLANK),
                new Text("."));
        sendError.setVisible(true);
    }

    private void setSending(boolean sending) {
        sendButton.setText(sending ? "Sending…" : "Send");
        sendButton.setEnabled(!sending);
        closeButton.setEnabled(!sending);
        feedbackField.setReadOnly(sending);
        emailField.setReadOnly(sending);
        setCloseOnEsc(!sending);
        setCloseOnOutsideClick(!sending);
    }

    private void showOutcome(boolean sent) {
        setSending(false);
        if (!sent) {
            // A repeated failure gets another text, because the same text again looks as if nothing happened.
            showErrorWithIssueLink(
                    lastSendFailed
                            ? "Your feedback still could not be sent. Try again later, or"
                            : "Your feedback could not be sent. Try again in a moment, or");
            lastSendFailed = true;
            return;
        }
        feedbackField.clear();
        // clear() marks the empty required field as invalid. The error would show during the close animation.
        feedbackField.setInvalid(false);
        close();
        Notification.show("Thank you. Your feedback has been sent.").addThemeVariants(NotificationVariant.SUCCESS);
    }

    /** A text area that makes the protected {@code validate()} public. */
    private static final class ValidatableTextArea extends TextArea {

        @Override
        public void validate() {
            super.validate();
        }
    }
}
