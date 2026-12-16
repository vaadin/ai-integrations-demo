package com.vaadin.demo.nordicsupply.domain;

/**
 * The views that write to the activity log. The {@code view_name} column stores the name of the constant. Each view
 * has a label and a description of the data that its model can read in addition to the prompt.
 */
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

    /** Returns the name of the view as the user interface shows it. */
    public String label() {
        return label;
    }

    /**
     * Returns a description of the data that the view's model can read in addition to the prompt. The activity log
     * stores it with every AI request.
     */
    public String modelCouldSee() {
        return modelCouldSee;
    }
}
