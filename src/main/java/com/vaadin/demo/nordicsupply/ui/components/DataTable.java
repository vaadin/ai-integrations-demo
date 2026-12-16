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

/**
 * A read-only grid with a search field. It loads its rows lazily, page by page, from a repository query. The Orders,
 * Customers, Products and Activity Log views use it.
 * <p>
 * A view passes the sort order and the repository method that loads a page. Then it adds its columns with the method
 * for each data type, such as {@link #text}, {@link #date} or {@link #money}.
 * <p>
 * Amounts and counts are formatted in the locale of the UI. The table reads the locale once, because the application
 * has only one locale. Dates and times have a fixed format that does not depend on the locale. The search text is
 * passed to the repository query as a parameter, so it never becomes part of the SQL.
 */
public class DataTable<T> extends VerticalLayout {

    private static final String NO_MATCHES = "No matches";

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Grid<T> grid = new Grid<>();
    private final TextField search = new TextField();
    private final Locale locale = getLocale();

    /** The text that the grid shows when it has no rows and the search field is empty. */
    private String emptyStateText = NO_MATCHES;

    /** The columns that were added with {@link #longText}. They take the width that the other columns leave. */
    private final List<Grid.Column<T>> longTexts = new ArrayList<>();

    /**
     * @param name the accessible name of the grid. It says what the rows are.
     * @param sort the sort order of the rows. It must give every row a fixed position, for example with a unique
     *     column as the last sort key. Otherwise paging can show a row twice.
     * @param fetch the repository query. It receives a {@link SearchTerms#like} term and the page to load.
     * @param searchPlaceholder the placeholder of the search field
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
        // The first callback converts the grid's page to a Spring PageRequest with the view's sort order. The second
        // callback needs only the total count, so it requests one unsorted row.
        grid.setItemsPageable(
                page -> fetch.apply(term(), PageRequest.of(page.getPageNumber(), page.getPageSize(), sort))
                        .getContent(),
                page -> fetch.apply(term(), PageRequest.of(0, 1)).getTotalElements());
        add(search, grid);
        expand(grid);
    }

    /** Adds a column that shows text unchanged. */
    public void text(String header, ValueProvider<T, String> value) {
        column(grid.addColumn(value), header);
    }

    /**
     * Adds a column for text that can be long. The cell cuts off text that does not fit. Use {@link #itemDetails} to
     * show the full text. The column takes the width that the other columns leave. The other columns keep the width
     * of their content.
     */
    public void longText(String header, ValueProvider<T, String> value) {
        longTexts.add(column(grid.addColumn(value), header).setAutoWidth(false).setWidth("10rem"));
        grid.getColumns().forEach(column -> column.setFlexGrow(longTexts.contains(column) ? 1 : 0));
    }

    /** Sets the renderer for the item details of the grid. A click on a row shows or hides its details. */
    public void itemDetails(Renderer<T> details) {
        grid.setItemDetailsRenderer(details);
    }

    /** Adds a date column in ISO format, for example {@code 2026-08-28}. */
    public void date(String header, ValueProvider<T, LocalDate> value) {
        column(grid.addColumn(new LocalDateRenderer<>(value, () -> DateTimeFormatter.ISO_LOCAL_DATE)), header);
    }

    /** Adds a column for a date with a time to the second, for example {@code 2026-09-07 14:03:12}. */
    public void dateTime(String header, ValueProvider<T, LocalDateTime> value) {
        column(grid.addColumn(new LocalDateTimeRenderer<>(value, () -> DATE_TIME)), header);
    }

    /**
     * Adds a column for amounts of money. The values have grouping separators and two decimals and are aligned to the
     * end. They have no currency symbol, so the header must name the currency.
     */
    public void money(String header, ValueProvider<T, Number> value) {
        var format = NumberFormat.getNumberInstance(locale);
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        column(grid.addColumn(new NumberRenderer<>(value, format)), header).setTextAlign(ColumnTextAlign.END);
    }

    /** Adds a column for counts. The values have grouping separators and no decimals and are aligned to the end. */
    public void number(String header, ValueProvider<T, Number> value) {
        column(grid.addColumn(new NumberRenderer<>(value, NumberFormat.getIntegerInstance(locale))), header)
                .setTextAlign(ColumnTextAlign.END);
    }

    /** Adds a column that shows a boolean as "Yes" or "No". */
    public void flag(String header, ValueProvider<T, Boolean> value) {
        column(grid.addColumn(row -> value.apply(row) ? "Yes" : "No"), header);
    }

    /**
     * Sets the header and makes the column resizable and as wide as its content. While the table has no long-text
     * column, all columns share the remaining width.
     */
    private Grid.Column<T> column(Grid.Column<T> column, String header) {
        return column.setHeader(header).setAutoWidth(true).setResizable(true).setFlexGrow(longTexts.isEmpty() ? 1 : 0);
    }

    /**
     * Sets the text that the grid shows when the table has no rows at all. A search without results still shows
     * "No matches".
     */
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
