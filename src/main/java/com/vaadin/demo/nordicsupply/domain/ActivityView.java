package com.vaadin.demo.nordicsupply.domain;

/** The views that write to the activity log. */
public enum ActivityView {
    DASHBOARD(
            "Dashboard",
            "The database schema, today's date, this widget's chat, query and any chart configuration; never a row"),
    CLAIM_FORM(
            "Claims",
            "The attached message, the claim form, and the customers, contacts, orders and shipments it looked up");

    private final String label;
    private final String modelCouldSee;

    ActivityView(String label, String modelCouldSee) {
        this.label = label;
        this.modelCouldSee = modelCouldSee;
    }

    public String label() {
        return label;
    }

    public String modelCouldSee() {
        return modelCouldSee;
    }
}
