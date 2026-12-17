package com.vaadin.demo.nordicsupply.domain;

/** The processing status of a claim. */
public enum ClaimStatus {
    NEW,
    UNDER_REVIEW,
    AWAITING_CUSTOMER,
    APPROVED,
    REJECTED,
    RESOLVED,
    CLOSED
}
