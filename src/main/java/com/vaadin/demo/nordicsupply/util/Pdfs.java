package com.vaadin.demo.nordicsupply.util;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.util.Matrix;

/**
 * Creates and shortens PDFs. {@link #fromPages} creates a PDF that has the structure of a scan with OCR: every page
 * is an image with an invisible text layer over it. A person sees the image. A program that extracts the text of the
 * PDF finds each word at the position where the image shows it. The demo creates its example documents this way.
 */
public final class Pdfs {

    public static final String MIME_TYPE = "application/pdf";

    /**
     * A piece of text on a page image. All positions and lengths are in pixels of the image.
     *
     * @param x the horizontal position where the text starts
     * @param y the vertical position of the text baseline, measured from the top of the image
     * @param size the font size
     * @param width the width of the text on the image
     * @param angle the clockwise rotation of the text around its start position, in degrees
     */
    public record Run(String text, double x, double y, double size, double width, double angle) {}

    /** A page image and the text that the image shows. */
    public record Page(BufferedImage image, List<Run> text) {}

    /** PDF points per inch. An image of {@code n} pixels at {@code dpi} is {@code n * 72 / dpi} points long. */
    private static final float POINTS_PER_INCH = 72f;

    /**
     * The JPEG quality of the page images in the PDF. The value is typical for a scan and keeps the PDF small enough
     * to send to a model.
     */
    private static final float PAGE_JPEG_QUALITY = 0.86f;

    /** The seed for the document ID in the PDF trailer. A fixed seed makes the bytes of the PDF reproducible. */
    private static final long DOCUMENT_ID = 20260907L;

    private Pdfs() {}

    /**
     * Creates a PDF with one page per image. Each page has the size of its image at the given resolution and contains
     * the text of the page as an invisible text layer.
     * <p>
     * The text layer uses Helvetica. Each run is scaled horizontally to the width that it has on the image and is
     * rotated by the same angle, so that the invisible text covers the visible text. A character that Helvetica
     * cannot encode is replaced by a question mark.
     *
     * @param dpi the resolution of the page images, in pixels per inch
     * @throws UncheckedIOException when PDFBox cannot write the document
     */
    public static byte[] fromPages(List<Page> pages, float dpi) {
        try (var document = new PDDocument()) {
            // PDFBox otherwise derives the document ID from the current time. With a fixed seed, the same pages
            // give the same bytes.
            document.setDocumentId(DOCUMENT_ID);
            var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            var scale = POINTS_PER_INCH / dpi;
            for (var page : pages) {
                var width = page.image().getWidth() * scale;
                var height = page.image().getHeight() * scale;
                var sheet = new PDPage(new PDRectangle(width, height));
                document.addPage(sheet);
                var content = JPEGFactory.createFromImage(document, page.image(), PAGE_JPEG_QUALITY);
                try (var stream = new PDPageContentStream(document, sheet)) {
                    stream.drawImage(content, 0, 0, width, height);
                    stream.beginText();
                    stream.setRenderingMode(RenderingMode.NEITHER);
                    for (var run : page.text()) {
                        write(stream, font, run, scale, height);
                    }
                    stream.endText();
                }
            }
            var out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("could not write the PDF", e);
        }
    }

    /**
     * Returns a new PDF with only the first {@code count} pages. Returns the given byte array itself when the PDF has
     * {@code count} pages or fewer.
     *
     * @throws UncheckedIOException when PDFBox cannot read the document
     */
    public static byte[] firstPages(byte[] pdf, int count) {
        try (var document = Loader.loadPDF(pdf)) {
            if (document.getNumberOfPages() <= count) {
                return pdf;
            }
            while (document.getNumberOfPages() > count) {
                document.removePage(document.getNumberOfPages() - 1);
            }
            var out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("could not read the PDF", e);
        }
    }

    /** Writes one run of the invisible text layer with the position, rotation and width that it has on the image. */
    private static void write(PDPageContentStream stream, PDFont font, Run run, float scale, float pageHeight)
            throws IOException {
        var text = writable(font, run.text());
        var size = (float) (run.size() * scale);
        var natural = font.getStringWidth(text) / 1000 * size;
        if (natural <= 0) {
            return;
        }
        stream.setFont(font, size);
        stream.setHorizontalScaling((float) (run.width() * scale / natural * 100));
        // In the image, y grows downwards and the angle is clockwise. In the PDF, y grows upwards and a positive angle
        // is counterclockwise, so the angle is negated.
        stream.setTextMatrix(Matrix.getRotateInstance(
                Math.toRadians(-run.angle()), (float) (run.x() * scale), (float) (pageHeight - run.y() * scale)));
        stream.showText(text);
    }

    /** Returns the text with every character that the font cannot encode replaced by a question mark. */
    private static String writable(PDFont font, String text) {
        var out = new StringBuilder();
        text.codePoints().forEach(point -> {
            var character = Character.toString(point);
            try {
                font.encode(character);
                out.append(character);
            } catch (IOException | IllegalArgumentException e) {
                out.append('?');
            }
        });
        return out.toString();
    }
}
