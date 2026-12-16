package com.vaadin.demo.nordicsupply.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

/**
 * Gives access to the files of the bundled Nordic Supply dataset in {@code classpath:data/nordic_supply/}: the schema
 * script, the loader script, the schema text for the model and the CSV files. Other classes read these files through
 * this bean and pass a path inside the dataset.
 */
public class PackData {

    private static final String ROOT = "data/nordic_supply/";

    /**
     * Returns a file of the dataset as text. {@code relative} is its path in the dataset, for example
     * {@code sql/schema-h2.sql}.
     */
    public String read(String relative) throws IOException {
        return resource(relative).getContentAsString(StandardCharsets.UTF_8);
    }

    /** Returns a file of the dataset as a resource. {@code relative} is its path in the dataset. */
    public Resource resource(String relative) {
        return new ClassPathResource(ROOT + relative);
    }
}
