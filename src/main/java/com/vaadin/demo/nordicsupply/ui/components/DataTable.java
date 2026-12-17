package com.vaadin.demo.nordicsupply.ui.components;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;

import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.renderer.LocalDateRenderer;
import com.vaadin.flow.data.renderer.LocalDateTimeRenderer;
import com.vaadin.flow.data.renderer.NumberRenderer;
import com.vaadin.flow.data.renderer.Renderer;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.function.ValueProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.vaadin.demo.nordicsupply.data.SearchTerms;

/** A read-only grid with a search field. It loads its rows lazily, page by page, from a repository query. */
public class DataTable<T> extends VerticalLayout {

    private static final String NO_MATCHES = "No matches";

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Grid<T> grid = new Grid<>();
    private final TextField search = new TextField();
    private final Locale locale = getLocale();

    private String emptyStateText = NO_MATCHES;

    private final List<Grid.Column<T>> longTexts = new ArrayList<>();

    /**
     * @param sort the sort order of the rows. It must give every row a fixed position, for example with a unique
     *     column as the last sort key. Otherwise paging can show a row twice.
     */
    public DataTable(String name, Sort sort, BiFunction<String, Pageable, Page<T>> fetch, String searchPlaceholder) {
        addClassNames("data-table", "aura-surface");
        setPadding(false);
        setSpacing(false);
        setWidth(null);
        search.setPlaceholder(searchPlaceholder);
        search.setPrefixComponent(VaadinIcon.SEARCH.create());
        search.setClearButtonVisible(true);
        search.setValueChangeMode(ValueChangeMode.LAZY);
        search.addValueChangeListener(e -> {
            grid.setEmptyStateText(term().isEmpty() ? emptyStateText : NO_MATCHES);
            grid.getDataProvider().refreshAll();
            grid.scrollToStart();
            grid.recalculateColumnWidths();
        });
        grid.setAriaLabel(name);
        grid.setSelectionMode(Grid.SelectionMode.NONE);
        grid.setEmptyStateText(NO_MATCHES);
        // The second callback needs only the total count, so it requests one unsorted row.
        grid.setItemsPageable(
                page -> fetch.apply(term(), PageRequest.of(page.getPageNumber(), page.getPageSize(), sort))
                        .getContent(),
                page -> fetch.apply(term(), PageRequest.of(0, 1)).getTotalElements());
        add(search, grid);
        expand(grid);
    }

    public void text(String header, ValueProvider<T, String> value) {
        column(grid.addColumn(value), header);
    }

    public void longText(String header, ValueProvider<T, String> value) {
        longTexts.add(column(grid.addColumn(value), header).setAutoWidth(false).setWidth("10rem"));
        grid.getColumns().forEach(column -> column.setFlexGrow(longTexts.contains(column) ? 1 : 0));
    }

    public void itemDetails(Renderer<T> details) {
        grid.setItemDetailsRenderer(details);
    }

    public void date(String header, ValueProvider<T, LocalDate> value) {
        column(grid.addColumn(new LocalDateRenderer<>(value, () -> DateTimeFormatter.ISO_LOCAL_DATE)), header);
    }

    public void dateTime(String header, ValueProvider<T, LocalDateTime> value) {
        column(grid.addColumn(new LocalDateTimeRenderer<>(value, () -> DATE_TIME)), header);
    }

    public void money(String header, ValueProvider<T, Number> value) {
        var format = NumberFormat.getNumberInstance(locale);
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        column(grid.addColumn(new NumberRenderer<>(value, format)), header).setTextAlign(ColumnTextAlign.END);
    }

    public void number(String header, ValueProvider<T, Number> value) {
        column(grid.addColumn(new NumberRenderer<>(value, NumberFormat.getIntegerInstance(locale))), header)
                .setTextAlign(ColumnTextAlign.END);
    }

    public void flag(String header, ValueProvider<T, Boolean> value) {
        column(grid.addColumn(row -> value.apply(row) ? "Yes" : "No"), header);
    }

    private Grid.Column<T> column(Grid.Column<T> column, String header) {
        return column.setHeader(header).setAutoWidth(true).setResizable(true).setFlexGrow(longTexts.isEmpty() ? 1 : 0);
    }

    public void setEmptyStateText(String text) {
        emptyStateText = text;
        if (term().isEmpty()) {
            grid.setEmptyStateText(text);
        }
    }

    private String term() {
        return SearchTerms.like(search.getValue());
    }
}
