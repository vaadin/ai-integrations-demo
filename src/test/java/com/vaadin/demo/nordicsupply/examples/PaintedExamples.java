package com.vaadin.demo.nordicsupply.examples;

/** Holds one set of example documents for all tests, because painting them takes some time. */
public final class PaintedExamples {

    public static final ExampleDocuments ALL = new ExampleDocuments();

    private PaintedExamples() {}

    /** Returns the example with the given file name. */
    public static ExampleDocument named(String name) {
        return ALL.all().stream()
                .filter(example -> example.name().equals(name))
                .findFirst()
                .orElseThrow();
    }
}
