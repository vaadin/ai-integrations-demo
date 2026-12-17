package com.vaadin.demo.nordicsupply.util;

import org.springframework.core.NestedExceptionUtils;

/**
 * Creates a short error message from an exception. A JDBC exception is wrapped in several other exceptions, and only
 * the message of the root cause describes the problem.
 */
public final class Errors {

    private Errors() {}

    /**
     * Returns the message of the root cause, cut to {@code maxLength} Unicode code points. Half a surrogate pair is
     * invalid text, and a model API can reject a request that contains it.
     */
    public static String rootMessage(Throwable t, int maxLength) {
        var cause = NestedExceptionUtils.getMostSpecificCause(t);
        var message = cause.getMessage() != null
                ? cause.getMessage()
                : cause.getClass().getSimpleName();
        return message.codePointCount(0, message.length()) > maxLength
                ? message.substring(0, message.offsetByCodePoints(0, maxLength)) + "…"
                : message;
    }
}
