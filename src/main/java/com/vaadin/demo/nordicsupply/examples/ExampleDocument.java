package com.vaadin.demo.nordicsupply.examples;

import com.vaadin.flow.component.ai.common.AiAttachment;

import com.vaadin.demo.nordicsupply.util.Pdfs;

/** One example document that the Claims view offers for trying the assistant. */
public record ExampleDocument(AiAttachment attachment, String kind, String country) {

    public String name() {
        return attachment.name();
    }

    public boolean isPdf() {
        return Pdfs.MIME_TYPE.equals(attachment.mimeType());
    }
}
