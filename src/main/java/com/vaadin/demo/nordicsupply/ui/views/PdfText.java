package com.vaadin.demo.nordicsupply.ui.views;

import java.io.IOException;
import java.io.Serializable;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.vaadin.flow.component.ai.common.Rect;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * The text of a PDF's pages with the position of each character. {@link AttachmentViewer} uses it to outline a
 * snippet exactly where the text is on the page, because the model only estimates the rectangle of a snippet.
 */
final class PdfText implements Serializable {

    private static final float PADDING = 1.5f;

    /** Whitespace is collapsed to single spaces. The box of a space is {@code null}. */
    private record Page(String text, List<Rect> boxes) implements Serializable {}

    private final List<Page> pages;

    private PdfText(List<Page> pages) {
        this.pages = pages;
    }

    static PdfText of(PDDocument document, int maxPages) throws IOException {
        var stripper = new Stripper();
        stripper.setSortByPosition(true);
        stripper.setEndPage(maxPages);
        stripper.writeText(document, Writer.nullWriter());
        return new PdfText(stripper.pages.stream()
                .map(page -> new Page(page.text.toString(), Collections.unmodifiableList(page.boxes)))
                .toList());
    }

    Optional<List<Rect>> find(String snippet, int page, Rect estimate) {
        var pattern = ValueSources.pattern(snippet);
        if (pattern.isEmpty() || page < 1 || page > pages.size()) {
            return Optional.empty();
        }
        var on = pages.get(page - 1);
        var found = pattern.get().matcher(on.text());
        List<Rect> nearest = null;
        double best = Double.MAX_VALUE;
        for (int at = 0; found.find(at); at = found.start() + 1) {
            var lines = lines(on.boxes().subList(found.start(), found.end()));
            if (lines.isEmpty()) {
                continue;
            }
            var distance = distance(lines.getFirst(), estimate);
            if (distance < best) {
                best = distance;
                nearest = lines;
            }
        }
        return Optional.ofNullable(nearest);
    }

    private static List<Rect> lines(List<Rect> characters) {
        var lines = new ArrayList<Rect>();
        for (var box : characters) {
            if (box == null) {
                continue;
            }
            var last = lines.isEmpty() ? null : lines.getLast();
            if (last != null && Math.abs(last.y() - box.y()) < box.height() / 2) {
                var left = Math.min(last.x(), box.x());
                var right = Math.max(last.x() + last.width(), box.x() + box.width());
                var top = Math.min(last.y(), box.y());
                var bottom = Math.max(last.y() + last.height(), box.y() + box.height());
                lines.set(lines.size() - 1, new Rect(left, top, right - left, bottom - top));
            } else {
                lines.add(box);
            }
        }
        lines.sort(Comparator.comparingDouble(Rect::y));
        return lines;
    }

    private static double distance(Rect a, Rect b) {
        if (b == null) {
            return 0;
        }
        var dx = (a.x() + a.width() / 2) - (b.x() + b.width() / 2);
        var dy = (a.y() + a.height() / 2) - (b.y() + b.height() / 2);
        return dx * dx + dy * dy;
    }

    private static final class Stripper extends PDFTextStripper {

        private static final class Collected {
            final StringBuilder text = new StringBuilder();
            final List<Rect> boxes = new ArrayList<>();
        }

        final List<Collected> pages = new ArrayList<>();

        @Override
        protected void startPage(PDPage page) throws IOException {
            pages.add(new Collected());
            super.startPage(page);
        }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
            var page = pages.getLast();
            for (var position : positions) {
                var unicode = position.getUnicode();
                if (unicode == null || unicode.isBlank()) {
                    space(page);
                    continue;
                }
                // A ligature is one text position with several characters. Each character gets the same box.
                var box = box(position);
                for (int i = 0; i < unicode.length(); i++) {
                    page.text.append(unicode.charAt(i));
                    page.boxes.add(box);
                }
            }
        }

        @Override
        protected void writeWordSeparator() {
            space(pages.getLast());
        }

        @Override
        protected void writeLineSeparator() {
            space(pages.getLast());
        }

        private static void space(Collected page) {
            if (!page.text.isEmpty() && page.text.charAt(page.text.length() - 1) != ' ') {
                page.text.append(' ');
                page.boxes.add(null);
            }
        }

        private static Rect box(TextPosition position) {
            var width = position.getPageWidth();
            var height = position.getPageHeight();
            var size = position.getFontSizeInPt();
            // A Rect must be inside the page, so the coordinates are clamped to it.
            var left = Math.clamp(position.getXDirAdj() - PADDING, 0, width);
            var right = Math.clamp(position.getXDirAdj() + position.getWidthDirAdj() + PADDING, 0, width);
            var top = Math.clamp(position.getYDirAdj() - size * 0.8f - PADDING, 0, height);
            var bottom = Math.clamp(position.getYDirAdj() + size * 0.25f + PADDING, 0, height);
            if (right <= left || bottom <= top) {
                return null;
            }
            return new Rect(left / width, top / height, (right - left) / width, (bottom - top) / height);
        }
    }
}
