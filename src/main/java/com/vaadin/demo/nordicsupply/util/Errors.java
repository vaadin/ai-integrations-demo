package com.vaadin.demo.nordicsupply.util;

import org.springframework.core.NestedExceptionUtils;

/**
 * Creates a short error message from an exception. The demo uses it for database errors. A JDBC exception is wrapped
 * in several other exceptions, and only the message of the root cause describes the problem.
 */
public final class Errors {

    private Errors() {}

    /**
     * Returns the message of the root cause, or the simple class name of the root cause when it has no message. A
     * message longer than {@code maxLength} characters is cut to that length and gets an ellipsis at the end.
     * <p>
     * The length is counted in Unicode code points. A character outside the Basic Multilingual Plane, such as an
     * emoji, counts as one character and is never cut in half. Half a surrogate pair is invalid text, and a model API
     * can reject a request that contains it.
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
