package com.vaadin.demo.nordicsupply.examples;

import com.vaadin.flow.component.ai.common.AiAttachment;

import com.vaadin.demo.nordicsupply.util.Pdfs;

/**
 * One example document that the Claims view offers for trying the assistant.
 *
 * @param attachment the file as it is sent to the model: its name, MIME type and content
 * @param kind a short description of the document type, shown below the file name
 * @param country the country code of the customer who sent the document, as in the {@code country} column of the
 *     {@code customers} table. A demo user sees only the examples from the countries of their region.
 */
public record ExampleDocument(AiAttachment attachment, String kind, String country) {

    /** Returns the file name with its extension. */
    public String name() {
        return attachment.name();
    }

    /** Returns whether the file is a PDF. All other examples are images. */
    public boolean isPdf() {
        return Pdfs.MIME_TYPE.equals(attachment.mimeType());
    }
}
