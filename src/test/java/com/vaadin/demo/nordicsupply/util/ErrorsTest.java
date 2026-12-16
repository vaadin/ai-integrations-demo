package com.vaadin.demo.nordicsupply.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ErrorsTest {

    @Test
    void returnsMessageOfRootCause() {
        var failure = new IllegalStateException(
                "query failed", new RuntimeException("wrapped", new IllegalArgumentException("Column X not found")));

        assertThat(Errors.rootMessage(failure, 100)).isEqualTo("Column X not found");
    }

    @Test
    void cutsLongMessageWithEllipsisAndKeepsShortOne() {
        assertThat(Errors.rootMessage(new RuntimeException("x".repeat(50)), 10)).isEqualTo("x".repeat(10) + "…");
        assertThat(Errors.rootMessage(new RuntimeException("short"), 10)).isEqualTo("short");
        assertThat(Errors.rootMessage(new RuntimeException("x".repeat(10)), 10)).isEqualTo("x".repeat(10));
    }

    /** An emoji is two {@code char} values in a Java string, but it counts as one character. */
    @Test
    void doesNotCutSurrogatePairInHalf() {
        assertThat(Errors.rootMessage(new RuntimeException("x".repeat(9) + "\uD83D\uDE9A trucks"), 10))
                .isEqualTo("x".repeat(9) + "\uD83D\uDE9A…");
        assertThat(Errors.rootMessage(new RuntimeException("\uD83D\uDE9A".repeat(3)), 3))
                .isEqualTo("\uD83D\uDE9A".repeat(3));
    }

    @Test
    void returnsClassNameForCauseWithoutMessage() {
        assertThat(Errors.rootMessage(new IllegalStateException("wrapped", new NullPointerException()), 40))
                .isEqualTo("NullPointerException");
    }
}
