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
 * Connects one {@code AiOrchestrator} to the {@link AiBudget}.
 * {@link #admit(RequestInterceptor.RequestInterceptEvent)} is the request interceptor, and {@link #closing} wraps the
 * response listener to close the turn. A view that sends its prompts itself with {@code AiOrchestrator.prompt} calls
 * {@link #admit(String, List, Runnable, Consumer)} instead of registering the interceptor.
 * <p>
 * Both {@code admit} methods and {@link #refusal} must run on the Vaadin request thread, where the client IP address
 * is available. The orchestrator calls the response listener in a {@code UI.access} task with the session locked.
 * When the UI is already detached, the orchestrator still calls the listener, but without the session lock.
 */
public final class TurnGuard {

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

    private final AtomicReference<AiBudget.Turn> turn = new AtomicReference<>();

    TurnGuard(AiBudget budget, UsageLog usage, String feature, UUID visit) {
        this.budget = budget;
        this.usage = usage;
        this.feature = feature;
        this.visit = visit;
    }

    public AiBudgetProperties limits() {
        return budget.limits();
    }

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
     * Runs {@code start} when the budget allows the request. The orchestrator that {@code start} sends the prompt to
     * must have the listener from {@link #closing}, or the turn stays open until the deadline.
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
     * The returned listener closes the turn before it calls {@code next}, so the budget gets its slots back even when
     * {@code next} throws.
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
     * Rejects a file that is larger than {@code maxFileSize} and a plain text message that is longer than
     * {@code maxTextLength}. The browser checks the file size too, but a request that does not come from the browser
     * skips that check.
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

    private Request request(String prompt, List<AiAttachment> attachments) {
        return new Request(Caller.current(visit), feature, prompt, attachments);
    }
}
