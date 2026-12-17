package com.vaadin.demo.nordicsupply.ai.budget;

import java.util.List;

import com.vaadin.flow.component.ai.common.AiAttachment;

/**
 * The data of one AI request.
 *
 * @param prompt {@code null} when an uploaded message was rejected before a prompt was created for it
 */
public record Request(Caller caller, String feature, String prompt, List<AiAttachment> attachments) {}
