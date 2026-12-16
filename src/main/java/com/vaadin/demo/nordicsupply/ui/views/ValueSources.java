package com.vaadin.demo.nordicsupply.ui.views;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.vaadin.flow.component.ai.common.SourceExtract;
import com.vaadin.flow.component.ai.common.ValueSource;

/**
 * Separates the two kinds of extracts in a {@link ValueSource}, which the AI reports for each form value.
 * <p>
 * A snippet is text that the model quotes from the customer message. The viewer highlights it in the message. The
 * reasoning is a sentence in which the model explains how the value follows from the message. A {@code ValueSource}
 * has no field for the reasoning. So the system prompt of {@link ClaimsView} tells the model to report it as one more
 * extract, without a location and with a text that starts with {@link #REASONING}. The snippets must be exact quotes,
 * because the highlighting searches for their text with {@link #pattern}.
 */
final class ValueSources {

    static final String REASONING = "Reasoning:";

    private ValueSources() {}

    static List<SourceExtract> snippets(ValueSource source) {
        return source.extracts().stream()
                .filter(extract -> !isReasoning(extract))
                .toList();
    }

    static Optional<String> reasoning(ValueSource source) {
        var reasoning = source.extracts().stream()
                .filter(ValueSources::isReasoning)
                .map(extract ->
                        extract.text().strip().substring(REASONING.length()).strip())
                .filter(text -> !text.isEmpty())
                .collect(Collectors.joining(" "));
        return reasoning.isEmpty() ? Optional.empty() : Optional.of(reasoning);
    }

    /**
     * Creates a pattern that matches the words of the snippet in order, ignores case, and accepts any whitespace
     * between the words. A model that quotes a message keeps the words but not always the line breaks.
     */
    static Optional<Pattern> pattern(String snippet) {
        if (snippet == null || snippet.isBlank()) {
            return Optional.empty();
        }
        var words = Arrays.stream(snippet.strip().split("\\s+")).map(Pattern::quote);
        return Optional.of(Pattern.compile(
                words.collect(Collectors.joining("\\s+")), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
    }

    private static boolean isReasoning(SourceExtract extract) {
        return extract.text() != null
                && extract.text().strip().regionMatches(true, 0, REASONING, 0, REASONING.length());
    }
}
