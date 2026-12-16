package com.vaadin.demo.nordicsupply.ai.budget;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.vaadin.flow.component.ai.common.AiAttachment;
import com.vaadin.flow.component.ai.orchestrator.RequestInterceptor.RequestInterceptEvent;
import com.vaadin.flow.component.ai.orchestrator.ResponseListener.ResponseEvent;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class TurnGuardTest {

    private static final UUID VISIT = UUID.randomUUID();

    /**
     * The caller of every request in these tests. The address is {@code null}, because a test has no Vaadin request.
     */
    private static final Caller CALLER = new Caller(VISIT, null);

    private final UsageLog usage = mock(UsageLog.class);

    private final TurnGuard guard = Budgets.budget(usage).guard("claims", VISIT);

    /**
     * The server must check the size too, because a request that does not come from the browser skips the browser's
     * check.
     */
    @Test
    void rejectsFileOverSizeLimit() {
        var cap = 10 * 1024 * 1024;
        var tooLarge = new AiAttachment("photo.jpg", "image/jpeg", new byte[cap + 1]);

        assertThat(guard.refusal(tooLarge)).contains("A file can have at most 10 MB.");
        assertThat(guard.refusal(new AiAttachment("photo.jpg", "image/jpeg", new byte[cap])))
                .isEmpty();
        // The message is rejected before the view creates a prompt for it, so the prompt is null.
        verify(usage).refused(new Request(CALLER, "claims", null, List.of(tooLarge)), "max-file-size");
    }

    @Test
    void formatsFileSizeLimitWithoutRounding() {
        var kilobytes = Budgets.withMaxFileSize(DataSize.ofKilobytes(300)).guard("claims", VISIT);

        assertThat(kilobytes.refusal(new AiAttachment("scan.pdf", "application/pdf", new byte[300 * 1024 + 1])))
                .contains("A file can have at most 300 KB.");
        assertThat(guard.fileCap()).isEqualTo("10 MB");
        assertThat(Budgets.withMaxFileSize(DataSize.ofBytes(1500))
                        .guard("claims", VISIT)
                        .fileCap())
                .isEqualTo("1500 bytes");
    }

    @Test
    void rejectsTextOverLengthLimitButNotPdf() {
        var longText = new AiAttachment(
                "Order 17.eml", "text/plain", "x".repeat(50_000).getBytes(UTF_8));
        var shortText = new AiAttachment("note.txt", "text/plain", "Three cartons missing.".getBytes(UTF_8));
        var longPdf = new AiAttachment("scan.pdf", "application/pdf", new byte[60_000]);

        assertThat(guard.refusal(longText))
                .contains("A message can have at most 20000 characters of text; this one has 50000.");
        assertThat(guard.refusal(shortText)).isEmpty();
        assertThat(guard.refusal(longPdf)).isEmpty();
        verify(usage).refused(new Request(CALLER, "claims", null, List.of(longText)), "max-text-length");
    }

    /** The guard rejects the question itself and records the rejection. It does not ask the budget. */
    @Test
    void rejectsQuestionOverLengthLimit() {
        var question = "x".repeat(Budgets.DEFAULTS.maxQuestionLength() + 1);
        var event = new RequestInterceptEvent(question, List.of());

        guard.admit(event);

        assertThat(event.isRejected()).isTrue();
        assertThat(event.getRejectionMessage())
                .isEqualTo("A question can have at most 500 characters; this one has 501.");
        verify(usage).refused(new Request(CALLER, "claims", question, List.of()), "max-question-length");
    }

    @Test
    void recordsTurnStartedByViewWithPromptAndAttachment() {
        var message = new AiAttachment("Order 17.eml", "text/plain", "Three cartons missing.".getBytes(UTF_8));
        var started = new AtomicBoolean();
        var answer = new ResponseEvent("Done.", null, null);

        guard.admit("Fill in the claim form.", List.of(message), () -> started.set(true), refusal -> {});
        guard.closing(event -> {}).onResponse(answer);

        assertThat(started).isTrue();
        verify(usage)
                .turnEnded(
                        eq(new Request(CALLER, "claims", "Fill in the claim form.", List.of(message))),
                        eq("answered"),
                        same(answer),
                        any());
    }

    @Test
    void recordsNothingForMessageWithinLimits() {
        guard.refusal(new AiAttachment("note.txt", "text/plain", "Three cartons missing.".getBytes(UTF_8)));

        verifyNoInteractions(usage);
    }
}
