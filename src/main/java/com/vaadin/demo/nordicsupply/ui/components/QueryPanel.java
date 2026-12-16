package com.vaadin.demo.nordicsupply.ui.components;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.Shortcuts;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.radiobutton.RadioButtonGroup;
import com.vaadin.flow.component.radiobutton.RadioGroupVariant;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.data.value.ValueChangeMode;

import com.vaadin.demo.nordicsupply.domain.WidgetType;

/**
 * The panel of the Dashboard view where the user asks a question to create a widget. It has buttons with suggested
 * questions, a text area with a chart or table selection and a send button, and a footnote about data privacy.
 * <p>
 * The panel does not call the model. It passes the question and the selected widget type to the {@code onAsk}
 * callback. The Dashboard view then creates an {@link InsightWidget} and sends the question through the widget's
 * orchestrator.
 * <p>
 * A click on a suggestion only fills in the question. The user must still send it, because every question is a paid
 * model request.
 */
public class QueryPanel extends Div {

    /** The privacy footnote. The model receives the database schema but never rows. */
    public static final String FOOTNOTE = "Schema-only queries · No data leaves your network";

    private static final String PLACEHOLDER = "Ask about orders, shipments, claims or customers";

    /** The question field. It grows with the text up to seven rows. Enter sends, Shift+Enter adds a line break. */
    private final TextArea question = new TextArea();

    /** The type of the new widget. The user interface calls a grid widget "Table". */
    private final RadioButtonGroup<WidgetType> type = new RadioButtonGroup<>();

    private final Div suggestionButtons = new Div();

    private final Map<WidgetType, List<String>> chips;
    private final BiConsumer<String, WidgetType> onAsk;

    /**
     * @param chips the suggested questions for each widget type. A type without an entry shows no suggestions.
     * @param maxQuestionLength the maximum length of a question, from the AI budget settings. A longer question stays
     *     in the field, and the field shows an error message.
     * @param onAsk receives the question and the selected widget type
     */
    public QueryPanel(
            Map<WidgetType, List<String>> chips, int maxQuestionLength, BiConsumer<String, WidgetType> onAsk) {
        this.chips = chips;
        this.onAsk = onAsk;
        addClassName("query-panel");

        question.setPlaceholder(PLACEHOLDER);
        question.setMaxLength(maxQuestionLength);
        question.setI18n(
                new TextArea.TextAreaI18n().setMaxLengthErrorMessage("At most " + maxQuestionLength + " characters"));
        question.setMinRows(1);
        question.setMaxRows(7);
        var send = new Button(new SvgIcon("icons/arrow-up.svg"), e -> submit(question.getValue()));
        send.setAriaLabel("Ask");
        send.setEnabled(false);
        send.addThemeVariants(ButtonVariant.SMALL);
        // Enter sends the question. The shortcut matches only Enter without modifier keys, so Shift+Enter still adds
        // a line break. The client sends the field's value to the server before the shortcut runs, so no typed text
        // is lost.
        Shortcuts.addShortcutListener(question, () -> submit(question.getValue()), Key.ENTER)
                .listenOn(question)
                .resetFocusOnActiveElement();
        question.setValueChangeMode(ValueChangeMode.EAGER);
        question.addValueChangeListener(e -> {
            if (question.getValue().isEmpty()) {
                send.removeThemeVariants(ButtonVariant.PRIMARY);
                send.setEnabled(false);
            } else {
                send.addThemeVariants(ButtonVariant.PRIMARY);
                send.setEnabled(true);
            }
        });
        question.setAutofocus(true);

        // Chart is the default, because a question about "by week" or "by carrier" usually asks for a chart.
        type.setAriaLabel("Render resulting widget as");
        type.setItems(WidgetType.CHART, WidgetType.GRID);
        type.setItemLabelGenerator(kind -> kind == WidgetType.CHART ? "Chart" : "Table");
        type.setValue(WidgetType.CHART);
        type.addClassName("prompt-type");
        type.setTooltipText("Resulting widget type");
        // The aura-surface class makes the group an Aura surface, as fields are. segmented.css uses the surface
        // colour as the background of the segments.
        type.addClassNames("segmented", "aura-surface");
        type.addThemeVariants(RadioGroupVariant.AURA_HORIZONTAL);
        type.addThemeName("small");

        type.addValueChangeListener(e -> showChips());
        suggestionButtons.addClassName("suggestions");
        showChips();
        var footnote = new Span(FOOTNOTE);
        footnote.addClassName("footnote");

        question.setAriaLabel("Create New Widget");
        var visibleLabel = new Div("Create New Widget");
        visibleLabel.getElement().setAttribute("aria-hidden", "true");
        question.setPrefixComponent(visibleLabel);
        question.setSuffixComponent(new Div(type, send));
        add(suggestionButtons, question, footnote);
    }

    private void showChips() {
        suggestionButtons.removeAll();
        var kind = type.getValue();
        var suggestions = chips.getOrDefault(kind, List.of());
        suggestionButtons.setVisible(!suggestions.isEmpty());
        for (var prompt : suggestions) {
            var b = new Button(prompt, e -> suggest(prompt));
            b.addThemeVariants(ButtonVariant.SMALL);
            b.addClassName("aura-accent-neutral");
            suggestionButtons.add(b);
        }
    }

    /** Replaces the text of the question field with a suggestion and focuses the field. Nothing is sent. */
    private void suggest(String chip) {
        question.setValue(chip);
        question.focus();
    }

    private void submit(String value) {
        var text = value == null ? "" : value.trim();
        // The field validates the maximum length on the server too, so a modified client cannot skip the check. A
        // question over the limit stays in the field, which is invalid and shows the error message.
        if (text.isEmpty() || question.isInvalid()) {
            question.focus();
            return;
        }
        question.clear();
        onAsk.accept(text, type.getValue());
    }
}
