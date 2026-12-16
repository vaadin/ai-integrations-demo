package com.vaadin.demo.nordicsupply.ui.components;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.radiobutton.RadioButtonGroup;
import com.vaadin.flow.component.textfield.TextArea;
import org.junit.jupiter.api.Test;

import com.vaadin.demo.nordicsupply.domain.WidgetType;

class QueryPanelTest {

    private record Asked(String question, WidgetType kind) {}

    private final List<Asked> asked = new ArrayList<>();
    private final QueryPanel panel = new QueryPanel(
            Map.of(
                    WidgetType.GRID, List.of("Claims open over 7 days"),
                    WidgetType.CHART, List.of("Orders per month", "Open claims by type")),
            500,
            (question, kind) -> asked.add(new Asked(question, kind)));

    @Test
    void sendsTrimmedQuestionWithTypeAndClearsField() {
        question().setValue("  Late shipments last month  ");

        send().click();

        assertThat(asked).containsExactly(new Asked("Late shipments last month", WidgetType.CHART));
        assertThat(question().getValue()).isEmpty();
    }

    @Test
    void doesNotSendBlankQuestion() {
        question().setValue("   ");

        send().click();

        assertThat(asked).isEmpty();
    }

    @Test
    void usesChartByDefaultAndSendsSelectedType() {
        assertThat(kind().getValue()).isEqualTo(WidgetType.CHART);

        kind().setValue(WidgetType.GRID);
        question().setValue("Claims");
        send().click();

        assertThat(asked).containsExactly(new Asked("Claims", WidgetType.GRID));
    }

    @Test
    void labelsTypesChartAndTable() {
        assertThat(kind().getListDataView().getItems().map(kind().getItemLabelGenerator()))
                .containsExactly("Chart", "Table");
    }

    @Test
    void showsSuggestionsForSelectedType() {
        assertThat(chips()).extracting(Button::getText).containsExactly("Orders per month", "Open claims by type");

        kind().setValue(WidgetType.GRID);

        assertThat(chips()).extracting(Button::getText).containsExactly("Claims open over 7 days");
    }

    /** Every sent question is a paid model request, so a click on a suggestion must not send it. */
    @Test
    void suggestionReplacesQuestionWithoutSending() {
        question().setValue("Late shipments");

        chips().getFirst().click();

        assertThat(question().getValue()).isEqualTo("Orders per month");
        assertThat(asked).isEmpty();

        send().click();

        assertThat(asked).containsExactly(new Asked("Orders per month", WidgetType.CHART));
    }

    @Test
    void sendsSuggestionWithTypeSelectedAtSendTime() {
        chips().getFirst().click();
        kind().setValue(WidgetType.GRID);

        send().click();

        assertThat(asked).containsExactly(new Asked("Orders per month", WidgetType.GRID));
    }

    @Test
    void setsMaxLengthOfQuestionField() {
        assertThat(question().getMaxLength()).isEqualTo(500);
    }

    /** The server checks the length too, because a modified client can send a longer question. */
    @Test
    void keepsQuestionOverLengthLimitInFieldWithError() {
        question().setValue("x".repeat(501));
        send().click();

        assertThat(asked).isEmpty();
        assertThat(question().isInvalid()).isTrue();
        assertThat(question().getErrorMessage()).isEqualTo("At most 500 characters");
        assertThat(question().getValue()).hasSize(501);

        question().setValue("x".repeat(500));
        send().click();

        assertThat(asked).singleElement().extracting(Asked::question).asString().hasSize(500);
        assertThat(question().isInvalid()).isFalse();
    }

    private TextArea question() {
        return descendants()
                .filter(TextArea.class::isInstance)
                .map(TextArea.class::cast)
                .findFirst()
                .orElseThrow();
    }

    /** Returns the send button. It is the only button that is not a suggestion. */
    private Button send() {
        return descendants()
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(button -> !chips().contains(button))
                .findFirst()
                .orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private RadioButtonGroup<WidgetType> kind() {
        return descendants()
                .filter(RadioButtonGroup.class::isInstance)
                .map(c -> (RadioButtonGroup<WidgetType>) c)
                .findFirst()
                .orElseThrow();
    }

    private List<Button> chips() {
        return descendants()
                .filter(c ->
                        c.getParent().map(p -> p.hasClassName("suggestions")).orElse(false))
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .toList();
    }

    private Stream<Component> descendants() {
        return descendants(panel);
    }

    private static Stream<Component> descendants(Component root) {
        return root.getChildren().flatMap(child -> Stream.concat(Stream.of(child), descendants(child)));
    }
}
