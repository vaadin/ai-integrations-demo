package com.vaadin.demo.nordicsupply.ui.views;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;

import com.vaadin.flow.component.ScrollIntoViewOption;
import com.vaadin.flow.component.Text;
import com.vaadin.flow.component.ai.common.AiAttachment;
import com.vaadin.flow.component.ai.common.ConfidenceLevel;
import com.vaadin.flow.component.ai.common.PageRegion;
import com.vaadin.flow.component.ai.common.Rect;
import com.vaadin.flow.component.ai.common.ValueSource;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Pre;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.vaadin.demo.nordicsupply.util.Images;
import com.vaadin.demo.nordicsupply.util.Pdfs;

/**
 * Shows a customer message and highlights the places that the AI read a form value from.
 * <p>
 * Vaadin's form filler reports the source of a value as text snippets. For a PDF or an image, each snippet has a
 * region of a page, in fractions of the page width and height. The viewer draws an outline over the page image and
 * positions it in percent.
 * <p>
 * The model only estimates the region. For a PDF, the viewer therefore searches for the snippet in the text of the
 * PDF and outlines the position of that text (see {@link PdfText}). It uses the model's region when it does not find
 * the text. A text message has no pages, so the viewer marks each snippet where it occurs in the text.
 */
class AttachmentViewer extends Div {

    private static final Logger LOG = LoggerFactory.getLogger(AttachmentViewer.class);

    static final int MAX_PAGES = 10;

    /**
     * Returns the attachment to send to the model. A PDF with more than {@link #MAX_PAGES} pages is cut to its first
     * {@code MAX_PAGES} pages, so that the model reads the same pages as the user sees.
     */
    static AiAttachment shownPages(AiAttachment attachment) {
        if (!Pdfs.MIME_TYPE.equals(attachment.mimeType())) {
            return attachment;
        }
        var pages = Pdfs.firstPages(attachment.data(), MAX_PAGES);
        return pages == attachment.data()
                ? attachment
                : new AiAttachment(attachment.name(), attachment.mimeType(), pages);
    }

    private static final float DPI = 144;

    private static final String SOURCE = "source";

    private final List<Div> pages = new ArrayList<>();
    /** The text of a PDF, or {@code null} for an image or a text. */
    private final PdfText printed;

    private final Pre text;
    private final String plain;
    private final String geometry;

    private ValueSource shown;

    AttachmentViewer(AiAttachment attachment) {
        addClassName("attachment");
        var name = attachment.name();
        var mimeType = attachment.mimeType();
        if (mimeType.startsWith("text/")) {
            plain = new String(attachment.data(), StandardCharsets.UTF_8);
            text = new Pre(plain);
            text.addClassName("attachment-text");
            add(text);
            geometry = "";
            printed = null;
            return;
        }
        plain = null;
        text = null;
        if (Pdfs.MIME_TYPE.equals(mimeType)) {
            var count = 0;
            var shape = "";
            PdfText layout = null;
            try (var document = Loader.loadPDF(attachment.data())) {
                count = Math.min(document.getNumberOfPages(), MAX_PAGES);
                shape = geometry(document);
                layout = PdfText.of(document, MAX_PAGES);
            } catch (IOException e) {
                // Not expected, because ClaimsView reads the PDF before it creates the viewer.
                LOG.warn("A PDF could not be read", e);
            }
            geometry = shape;
            printed = layout;
            for (int i = 0; i < count; i++) {
                addPage(new Image(rendered(attachment, i), count == 1 ? name : "Page " + (i + 1) + " of " + name));
            }
        } else {
            geometry = Images.size(attachment.data())
                    .map(size -> "an image " + size.width + " pixels wide and " + size.height + " pixels tall")
                    .orElse("");
            printed = null;
            var image = new Image(attachment.data(), name, mimeType);
            image.setAlt(name);
            addPage(image);
        }
        if (pages.isEmpty()) {
            add(new Paragraph("This file cannot be shown here, but the AI reads it all the same."));
        }
    }

    private void addPage(Image image) {
        var page = new Div(image);
        page.addClassName("attachment-page");
        pages.add(page);
        add(page);
    }

    String geometry() {
        return geometry;
    }

    void show(ValueSource source) {
        // The form reports a null source each time the focus moves between fields that the AI did not fill.
        if (Objects.equals(source, shown)) {
            return;
        }
        shown = source;
        if (text != null) {
            mark(source);
            return;
        }
        pages.forEach(page -> page.getChildren()
                .filter(child -> child instanceof Div box && box.hasClassName(SOURCE))
                .toList()
                .forEach(page::remove));
        if (source == null) {
            return;
        }
        Div first = null;
        var reasoning = ValueSources.reasoning(source);
        for (var extract : ValueSources.snippets(source)) {
            if (extract.location() instanceof PageRegion region
                    && region.page() >= 1
                    && region.page() <= pages.size()) {
                var places = printed == null
                        ? List.of(region.rect())
                        : printed.find(extract.text(), region.page(), region.rect())
                                .orElse(List.of(region.rect()));
                for (var place : places) {
                    var box = outline(reasoning.orElse(extract.text()), place, source.confidence());
                    pages.get(region.page() - 1).add(box);
                    first = first == null ? box : first;
                }
            }
        }
        if (first != null) {
            first.scrollIntoView(ScrollIntoViewOption.Behavior.SMOOTH, ScrollIntoViewOption.Block.NEAREST);
        }
    }

    private static Div outline(String title, Rect rect, ConfidenceLevel confidence) {
        var box = new Div();
        box.addClassNames(SOURCE, confidenceOf(confidence));
        box.setTitle(title);
        box.getStyle()
                .set("left", percent(rect.x()))
                .set("top", percent(rect.y()))
                .set("width", percent(rect.width()))
                .set("height", percent(rect.height()));
        return box;
    }

    private void mark(ValueSource source) {
        text.removeAll();
        var marks = new ArrayList<int[]>();
        if (source != null) {
            for (var extract : ValueSources.snippets(source)) {
                ValueSources.pattern(extract.text())
                        .map(pattern -> pattern.matcher(plain))
                        .filter(Matcher::find)
                        .map(found -> new int[] {found.start(), found.end()})
                        .filter(found -> marks.stream().noneMatch(m -> found[0] < m[1] && m[0] < found[1]))
                        .ifPresent(marks::add);
            }
        }
        marks.sort(Comparator.comparingInt(m -> m[0]));
        int from = 0;
        Span first = null;
        for (var m : marks) {
            text.add(new Text(plain.substring(from, m[0])));
            var marked = new Span(plain.substring(m[0], m[1]));
            marked.addClassNames(SOURCE, confidenceOf(source.confidence()));
            text.add(marked);
            first = first == null ? marked : first;
            from = m[1];
        }
        text.add(new Text(plain.substring(from)));
        if (first != null) {
            first.scrollIntoView(ScrollIntoViewOption.Behavior.SMOOTH, ScrollIntoViewOption.Block.NEAREST);
        }
    }

    /**
     * Creates a handler that renders one PDF page as a PNG image when the browser requests it. The rendering runs in
     * the download request and does not hold the session lock.
     */
    private static DownloadHandler rendered(AiAttachment pdf, int page) {
        return DownloadHandler.fromInputStream(event -> {
            try (var document = Loader.loadPDF(pdf.data())) {
                var png = Images.png(new PDFRenderer(document).renderImageWithDPI(page, DPI, ImageType.RGB));
                return new DownloadResponse(
                        new ByteArrayInputStream(png), pdf.name() + "-" + (page + 1) + ".png", "image/png", png.length);
            }
        });
    }

    private static String geometry(PDDocument document) {
        var count = document.getNumberOfPages();
        var sizes = new ArrayList<String>();
        for (var page : document.getPages()) {
            var box = page.getMediaBox();
            sizes.add(String.format(
                    Locale.ROOT, "%.0f points wide and %.0f points tall", box.getWidth(), box.getHeight()));
        }
        if (sizes.stream().distinct().count() == 1) {
            return "a PDF of " + count + " page" + (count == 1 ? "" : "s") + ", each " + sizes.getFirst();
        }
        var pages = new ArrayList<String>();
        for (int i = 0; i < sizes.size(); i++) {
            pages.add("page " + (i + 1) + " " + sizes.get(i));
        }
        return "a PDF of " + count + " pages: " + String.join("; ", pages);
    }

    private static String percent(double fraction) {
        return String.format(Locale.ROOT, "%.2f%%", fraction * 100);
    }

    private static String confidenceOf(ConfidenceLevel confidence) {
        return confidence == null ? "unrated" : confidence.name().toLowerCase(Locale.ROOT);
    }
}
