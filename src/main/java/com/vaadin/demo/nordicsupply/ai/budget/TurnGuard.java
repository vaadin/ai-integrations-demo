package com.vaadin.demo.nordicsupply.ai.budget;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import com.vaadin.flow.component.ai.common.AiAttachment;
import com.vaadin.flow.component.ai.orchestrator.RequestInterceptor;
import com.vaadin.flow.component.ai.orchestrator.ResponseListener;
import org.springframework.util.unit.DataSize;

/**
 * Connects one {@code AiOrchestrator} to the {@link AiBudget}, so that the view does not have to track turns itself. A
 * view gets a guard from {@link AiBudget#guard} and registers its callbacks on the orchestrator builder:
 * <ul>
 * <li>{@link #admit(RequestInterceptor.RequestInterceptEvent)} is the request interceptor. It checks each chat question
 *     against the limits before it is sent to the model, and rejects it with a message for the user.
 * <li>{@link #closing} wraps the response listener. It closes the turn when the response arrives.
 * </ul>
 * A view that sends its prompts itself with {@code AiOrchestrator.prompt} calls
 * {@link #admit(String, List, Runnable, Consumer)} instead of registering the interceptor. {@link #refusal} checks an
 * uploaded message before the view creates a prompt for it.
 * <p>
 * The guard checks the limits on length and file size itself and records these rejections in the {@link UsageLog}. The
 * budget records its own rejections and all turns.
 * <p>
 * One guard serves one orchestrator. It tracks a single turn, because an orchestrator runs one request at a time. Both
 * {@code admit} methods and {@link #refusal} must run on the Vaadin request thread, where the client IP address is
 * available. The orchestrator calls the response listener in a {@code UI.access} task with the session locked, after
 * the {@code onResponse} method of its controller. When the UI is already detached, the orchestrator still calls the
 * listener, but without the session lock.
 */
public final class TurnGuard {

    // The names of the limits that the guard checks itself. Each one is the name of a property under app.ai.
    static final String MAX_QUESTION_LENGTH = "max-question-length";

    static final String MAX_TEXT_LENGTH = "max-text-length";

    static final String MAX_FILE_SIZE = "max-file-size";

    private static final String TEXT = "text/plain";

    private static final long KILOBYTE = DataSize.ofKilobytes(1).toBytes();
    private static final long MEGABYTE = DataSize.ofMegabytes(1).toBytes();

    private final AiBudget budget;
    private final UsageLog usage;
    private final String feature;
    private final UUID visit;

    /** The running turn, or {@code null} when no request is running. */
    private final AtomicReference<AiBudget.Turn> turn = new AtomicReference<>();

    TurnGuard(AiBudget budget, UsageLog usage, String feature, UUID visit) {
        this.budget = budget;
        this.usage = usage;
        this.feature = feature;
        this.visit = visit;
    }

    /** Returns the configured limits. Views use them to limit their input fields. */
    public AiBudgetProperties limits() {
        return budget.limits();
    }

    /**
     * Formats the file size limit for messages to the user. Uses megabytes when the limit is a whole number of
     * megabytes, otherwise kilobytes when it is a whole number of kilobytes, otherwise bytes. The value is therefore
     * never rounded.
     *
     * @return the limit with its unit, such as "10 MB" or "300 KB"
     */
    public String fileCap() {
        var bytes = limits().maxFileSize().toBytes();
        if (bytes % MEGABYTE == 0) {
            return bytes / MEGABYTE + " MB";
        }
        if (bytes % KILOBYTE == 0) {
            return bytes / KILOBYTE + " KB";
        }
        return bytes + " bytes";
    }

    /**
     * The request interceptor for {@code AiOrchestrator.Builder.withRequestInterceptor}. Rejects a question that is
     * longer than {@code maxQuestionLength} or that the budget rejects. The chat then shows the reason in place of a
     * response, and nothing is sent to the model. Stores the turn of an allowed question until the listener from
     * {@link #closing} closes it.
     */
    public void admit(RequestInterceptor.RequestInterceptEvent event) {
        var request = request(event.getUserMessage(), event.getAttachments());
        var length = event.getUserMessage().length();
        var cap = limits().maxQuestionLength();
        if (length > cap) {
            usage.refused(request, MAX_QUESTION_LENGTH);
            event.reject("A question can have at most " + cap + " characters; this one has " + length + ".");
            return;
        }
        switch (budget.admit(request)) {
            case AiBudget.Refusal refused -> event.reject(refused.reason());
            case AiBudget.Turn admitted -> turn.set(admitted);
        }
    }

    /**
     * Checks a request that the view sends itself with {@code AiOrchestrator.prompt}, not from the chat input. Runs
     * {@code start} when the budget allows the request. Otherwise passes the reason to {@code refused}.
     *
     * @param prompt the text for the model
     * @param attachments the files sent with the prompt
     * @param start sends the same prompt and attachments to the orchestrator. The orchestrator must have the listener
     *     from {@link #closing}, or the turn stays open until the deadline.
     * @param refused receives the message for the user
     */
    public void admit(String prompt, List<AiAttachment> attachments, Runnable start, Consumer<String> refused) {
        switch (budget.admit(request(prompt, attachments))) {
            case AiBudget.Turn admitted -> {
                turn.set(admitted);
                start.run();
            }
            case AiBudget.Refusal refusal -> refused.accept(refusal.reason());
        }
    }

    /**
     * Wraps the view's response listener for {@code AiOrchestrator.Builder.withResponseListener}. The returned listener
     * closes the turn before it calls {@code next}, so the budget gets its slots back even when {@code next} throws.
     *
     * @param next the view's own listener
     * @return the listener to register
     */
    public ResponseListener closing(ResponseListener next) {
        return event -> {
            var ended = turn.getAndSet(null);
            if (ended != null) {
                ended.close(event);
            }
            next.onResponse(event);
        };
    }

    /**
     * Checks an uploaded or pasted message before the view creates a prompt for it. Rejects a file that is larger than
     * {@code maxFileSize}. The browser checks the size too, but a request that does not come from the browser skips
     * that check. Rejects a {@code text/plain} message that has more than {@code maxTextLength} characters. The guard
     * does not check the content of other file types. For those, only the file size and the model's own limits apply.
     * <p>
     * Records a rejection in the usage log with the name and size of the file. The prompt is {@code null}, because none
     * exists yet.
     *
     * @param message the message as the user provided it
     * @return the message for the user, or empty when the AI may read the message
     */
    public Optional<String> refusal(AiAttachment message) {
        if (message.data().length > limits().maxFileSize().toBytes()) {
            return refused(message, MAX_FILE_SIZE, "A file can have at most " + fileCap() + ".");
        }
        if (!TEXT.equals(message.mimeType())) {
            return Optional.empty();
        }
        var length = new String(message.data(), StandardCharsets.UTF_8).length();
        var textCap = limits().maxTextLength();
        if (length <= textCap) {
            return Optional.empty();
        }
        return refused(
                message,
                MAX_TEXT_LENGTH,
                "A message can have at most " + textCap + " characters of text; this one has " + length + ".");
    }

    private Optional<String> refused(AiAttachment message, String cap, String reason) {
        usage.refused(request(null, List.of(message)), cap);
        return Optional.of(reason);
    }

    /** Creates a {@link Request} with this guard's feature and the caller of the current Vaadin request. */
    private Request request(String prompt, List<AiAttachment> attachments) {
        return new Request(Caller.current(visit), feature, prompt, attachments);
    }
}
