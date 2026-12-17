package com.vaadin.demo.nordicsupply.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

/** Gives access to the files of the bundled Nordic Supply dataset in {@code classpath:data/nordic_supply/}. */
public class PackData {

    private static final String ROOT = "data/nordic_supply/";

    public String read(String relative) throws IOException {
        return resource(relative).getContentAsString(StandardCharsets.UTF_8);
    }

    public Resource resource(String relative) {
        return new ClassPathResource(ROOT + relative);
    }
}
