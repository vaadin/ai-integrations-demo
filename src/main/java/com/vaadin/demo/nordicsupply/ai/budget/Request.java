package com.vaadin.demo.nordicsupply.ai.budget;

import java.util.List;

import com.vaadin.flow.component.ai.common.AiAttachment;

/**
 * The data of one AI request: the caller, the feature, the prompt and its attachments. {@link AiBudget} allows or
 * rejects it, and {@link UsageLog} records it together with the outcome.
 *
 * @param caller the session and IP address that the request comes from
 * @param feature the name of the feature in the logs, {@code insights} or {@code claims}
 * @param prompt the text for the model, or {@code null} when an uploaded message was rejected before a prompt was
 *     created for it
 * @param attachments the files sent with the prompt. The usage log records only their names and sizes.
 */
public record Request(Caller caller, String feature, String prompt, List<AiAttachment> attachments) {}
