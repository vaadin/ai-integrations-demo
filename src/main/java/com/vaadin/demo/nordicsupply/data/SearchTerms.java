package com.vaadin.demo.nordicsupply.data;

/**
 * Converts the text of a search field to the {@code :term} parameter of the search queries in the repositories. An
 * empty term means "no filter". Any other term is a lower-case LIKE pattern that matches the text literally. The
 * queries declare {@code escape '\'}, so a typed {@code %}, {@code _} or {@code \} is not a wildcard.
 * <p>
 * This class converts the text to lower case in Java, and the queries convert the column with H2's {@code LOWER}.
 * Both use the JVM's default locale. {@code Application} sets that locale to {@code Locale.ROOT}, so the two results
 * match on every machine.
 */
public final class SearchTerms {

    private SearchTerms() {}

    /**
     * Returns {@code ""} for null or blank text. Otherwise returns {@code %text%}, with the text trimmed, in lower
     * case, and with the LIKE wildcards escaped.
     */
    public static String like(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        var literal = text.trim()
                .toLowerCase()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + literal + "%";
    }
}
