package com.vaadin.demo.nordicsupply.examples;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.vaadin.demo.nordicsupply.util.Pdfs;

/**
 * Paints one page of an example document with Java2D. It draws text, wrapped paragraphs, lines, boxes, handwriting,
 * stamps and signatures. It can also make a page look scanned or photographed.
 * <p>
 * The pages are bitmaps that are painted at start-up, so the repository contains no binary documents. The content
 * of each document is in {@link ExampleDocuments}. All random effects, such as the offset of handwritten letters and
 * the shape of a signature, use a seeded random generator. The same seed always paints the same page.
 * <p>
 * The painter records the position of every piece of text that it draws. {@link Pdfs#fromPages} adds this text to
 * the PDF as an invisible text layer, like a scan that was processed with OCR. The Claims view uses the text
 * positions to outline the source of a value on the page.
 */
final class DocumentPainter {

    /** The resolution of the painted pages. An A4 page at 150 dpi is 1240 x 1754 pixels. */
    static final float DPI = 150f;

    static final int A4_WIDTH = 1240;
    static final int A4_HEIGHT = 1754;

    static final Color INK = new Color(0x20, 0x20, 0x20);
    static final Color GREY = new Color(0x6b, 0x6b, 0x6b);
    static final Color RULE = new Color(0xcf, 0xcf, 0xcf);
    static final Color PAPER = Color.WHITE;
    /** The blue of a ballpoint pen, for handwriting and signatures. */
    static final Color PEN = new Color(0x1f, 0x3a, 0x93);
    /** The red of an ink stamp. */
    static final Color STAMP = new Color(0xb7, 0x1c, 0x1c);
    /** A semi-transparent yellow, for highlighter marks. */
    static final Color HIGHLIGHTER = new Color(0xff, 0xee, 0x58, 0x90);

    private static final float LINE_SPACING = 1.45f;
    private static final float HANDWRITING_TILT_DEGREES = -1.2f;
    /** The rotation of a scanned page. */
    private static final double SCAN_TILT_DEGREES = 0.7;

    private final BufferedImage image;
    private final Graphics2D g;
    private final Random random;
    private final List<Pdfs.Run> runs = new ArrayList<>();

    /**
     * Creates a blank page of the given size in pixels, filled with the background colour.
     *
     * @param seed the seed of the random generator. The same seed paints the same page.
     */
    DocumentPainter(int width, int height, Color background, long seed) {
        image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(background);
        g.fillRect(0, 0, width, height);
        random = new Random(seed);
    }

    /** Creates a white A4 page. */
    static DocumentPainter a4(long seed) {
        return new DocumentPainter(A4_WIDTH, A4_HEIGHT, PAPER, seed);
    }

    static Font sans(int size) {
        return new Font(Font.SANS_SERIF, Font.PLAIN, size);
    }

    static Font sansBold(int size) {
        return new Font(Font.SANS_SERIF, Font.BOLD, size);
    }

    static Font serif(int size) {
        return new Font(Font.SERIF, Font.PLAIN, size);
    }

    static Font serifBold(int size) {
        return new Font(Font.SERIF, Font.BOLD, size);
    }

    static Font mono(int size) {
        return new Font(Font.MONOSPACED, Font.PLAIN, size);
    }

    /** Returns the width of the text in the given font, in pixels. */
    int widthOf(String text, Font font) {
        return g.getFontMetrics(font).stringWidth(text);
    }

    /** Draws one line of text with its baseline at {@code y}. */
    DocumentPainter text(String text, int x, int y, Font font, Color color) {
        g.setFont(font);
        g.setColor(color);
        g.drawString(text, x, y);
        record(text, x, y, font.getSize2D(), widthOf(text, font), 0);
        return this;
    }

    /** Draws one line of text that ends at the x position {@code right}. */
    DocumentPainter textRight(String text, int right, int y, Font font, Color color) {
        return text(text, right - widthOf(text, font), y, font, color);
    }

    /**
     * Draws a paragraph that wraps at the given width. A line break in the text also starts a new line. The baseline
     * of the first line is at {@code y}.
     *
     * @return the baseline of the line after the paragraph
     */
    int paragraph(String text, int x, int y, int width, Font font, Color color) {
        int baseline = y;
        for (var line : wrap(text, width, font)) {
            text(line, x, baseline, font, color);
            baseline += lineHeight(font);
        }
        return baseline;
    }

    /**
     * Draws several paragraphs below each other with {@link #paragraph}. Adds {@code gap} pixels after each one.
     *
     * @return the baseline of the line after the last paragraph and its gap
     */
    int paragraphs(int x, int y, int width, Font font, Color color, int gap, String... texts) {
        int baseline = y;
        for (var text : texts) {
            baseline = paragraph(text, x, baseline, width, font, color) + gap;
        }
        return baseline;
    }

    /** Splits a text into lines that fit the given width. A line break in the text also starts a new line. */
    List<String> wrap(String text, int width, Font font) {
        var metrics = g.getFontMetrics(font);
        var lines = new ArrayList<String>();
        for (var block : text.split("\n")) {
            var line = new StringBuilder();
            for (var word : block.split(" ")) {
                var candidate = line.isEmpty() ? word : line + " " + word;
                if (metrics.stringWidth(candidate) > width && !line.isEmpty()) {
                    lines.add(line.toString());
                    line.setLength(0);
                    line.append(word);
                } else {
                    line.setLength(0);
                    line.append(candidate);
                }
            }
            lines.add(line.toString());
        }
        return lines;
    }

    /** Returns the line height that {@link #paragraph} uses for the font. */
    static int lineHeight(Font font) {
        return Math.round(font.getSize2D() * LINE_SPACING);
    }

    DocumentPainter rule(int x1, int y1, int x2, int y2, Color color, float width) {
        g.setColor(color);
        g.setStroke(new BasicStroke(width));
        g.drawLine(x1, y1, x2, y2);
        g.setStroke(new BasicStroke(1));
        return this;
    }

    /** Draws a box. The fill and the border are optional (null). A {@code radius} above 0 rounds the corners. */
    DocumentPainter box(int x, int y, int width, int height, Color fill, Color border, int radius) {
        if (fill != null) {
            g.setColor(fill);
            g.fillRoundRect(x, y, width, height, radius, radius);
        }
        if (border != null) {
            g.setColor(border);
            g.setStroke(new BasicStroke(1.5f));
            g.drawRoundRect(x, y, width, height, radius, radius);
            g.setStroke(new BasicStroke(1));
        }
        return this;
    }

    /** Draws a highlighter mark over the given area. */
    DocumentPainter highlight(int x, int y, int width, int height) {
        g.setColor(HIGHLIGHTER);
        g.fillRoundRect(x, y, width, height, 6, 6);
        return this;
    }

    /**
     * Draws text that looks handwritten. It uses an italic serif font, moves each letter up or down by a small
     * random amount and rotates the whole line slightly.
     */
    DocumentPainter handwriting(String text, int x, int y, int size, Color ink) {
        var font = new Font(Font.SERIF, Font.ITALIC, size);
        var metrics = g.getFontMetrics(font);
        var transform = g.getTransform();
        g.rotate(Math.toRadians(HANDWRITING_TILT_DEGREES), x, y);
        g.setFont(font);
        g.setColor(ink);
        float cursor = x;
        for (var c : text.toCharArray()) {
            float dy = (float) ((random.nextDouble() - 0.5) * size * 0.14);
            var letter = String.valueOf(c);
            g.drawString(letter, cursor, y + dy);
            g.drawString(letter, cursor + 0.6f, y + dy);
            cursor += metrics.charWidth(c) * 0.97f;
        }
        g.setTransform(transform);
        // The line is rotated around its start point, so the recorded text starts at the same point.
        record(text, x, y, size, cursor - x, HANDWRITING_TILT_DEGREES);
        return this;
    }

    /** Draws a handwritten cross for a checkbox, as two pen strokes. */
    DocumentPainter cross(int x, int y, int size, Color ink) {
        g.setColor(ink);
        g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        int jitter = random.nextInt(3);
        g.drawLine(x + 4, y + 3 + jitter, x + size - 3, y + size - 4);
        g.drawLine(x + size - 4 - jitter, y + 3, x + 3, y + size - 3);
        g.setStroke(new BasicStroke(1));
        return this;
    }

    /** Draws a signature of the given width as a few random loops. It starts at {@code x} on the baseline {@code y}. */
    DocumentPainter signature(int x, int y, int width, Color ink) {
        var path = new Path2D.Double();
        path.moveTo(x, y);
        int loops = 6;
        double step = width / (double) loops;
        double cursor = x;
        for (int i = 0; i < loops; i++) {
            double next = cursor + step;
            path.curveTo(
                    cursor + step * 0.3,
                    y - 26.0 - random.nextInt(22),
                    cursor + step * 0.6,
                    y + 8.0 + random.nextInt(12),
                    next,
                    y - random.nextInt(10));
            cursor = next;
        }
        g.setColor(ink);
        g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(path);
        g.setStroke(new BasicStroke(1));
        return this;
    }

    /** Draws an ink stamp: bold text in a rounded border, rotated by the given angle. */
    DocumentPainter stamp(String text, int x, int y, Color ink, double angleDegrees) {
        var font = sansBold(34);
        int width = widthOf(text, font) + 44;
        int height = 64;
        var transform = g.getTransform();
        var turn = AffineTransform.getRotateInstance(Math.toRadians(angleDegrees), x + width / 2.0, y + height / 2.0);
        g.transform(turn);
        g.setColor(new Color(ink.getRed(), ink.getGreen(), ink.getBlue(), 185));
        g.setStroke(new BasicStroke(4));
        g.drawRoundRect(x, y, width, height, 12, 12);
        g.setFont(font);
        g.drawString(text, x + 22, y + 44);
        g.setStroke(new BasicStroke(1));
        g.setTransform(transform);
        // The stamp is rotated around its centre, so the start point of its text is rotated in the same way.
        var start = turn.transform(new Point2D.Double(x + 22.0, y + 44.0), null);
        record(text, start.getX(), start.getY(), font.getSize2D(), widthOf(text, font), angleDegrees);
        return this;
    }

    /** Returns the page image with the recorded text. */
    Pdfs.Page page() {
        return new Pdfs.Page(image, List.copyOf(runs));
    }

    /**
     * Returns the top part of the page down to the given height, without the text that was drawn below it. A mail
     * client prints an email in this way: the page ends where the message ends.
     */
    Pdfs.Page page(int height) {
        return new Pdfs.Page(
                image.getSubimage(0, 0, image.getWidth(), Math.min(height, image.getHeight())),
                runs.stream().filter(run -> run.y() < height).toList());
    }

    /** Records a piece of text and its start point. The angle is the clockwise rotation around that point. */
    private void record(String text, double x, double y, double size, double width, double angleDegrees) {
        if (!text.isBlank()) {
            runs.add(new Pdfs.Run(text, x, y, size, width, angleDegrees));
        }
    }

    /**
     * Returns the page as a scan of the same size. The page is rotated slightly on an off-white background, with a
     * shadow along the left edge. The recorded text is rotated with the page.
     */
    Pdfs.Page scanned() {
        var scan = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        var s = scan.createGraphics();
        s.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        s.setColor(new Color(0xef, 0xee, 0xe9));
        s.fillRect(0, 0, scan.getWidth(), scan.getHeight());
        var askew = AffineTransform.getRotateInstance(
                Math.toRadians(SCAN_TILT_DEGREES), scan.getWidth() / 2.0, scan.getHeight() / 2.0);
        s.transform(askew);
        s.drawImage(image, 0, 0, null);
        s.setTransform(new AffineTransform());
        s.setPaint(new GradientPaint(0, 0, new Color(0, 0, 0, 44), 70, 0, new Color(0, 0, 0, 0)));
        s.fillRect(0, 0, 70, scan.getHeight());
        s.dispose();
        // Rotate the start point of each piece of text with the page, and add the page rotation to its angle.
        var text = runs.stream()
                .map(run -> {
                    var start = askew.transform(new Point2D.Double(run.x(), run.y()), null);
                    return new Pdfs.Run(
                            run.text(),
                            start.getX(),
                            start.getY(),
                            run.size(),
                            run.width(),
                            run.angle() + SCAN_TILT_DEGREES);
                })
                .toList();
        return new Pdfs.Page(scan, text);
    }

    /**
     * Returns the page as a phone photo: slightly rotated on a dark desk, with a shadow and a warm light from the top
     * left. The image is larger than the page because it includes the desk around it. A photo has no recorded text.
     */
    BufferedImage photographed() {
        int margin = 70;
        var photo = new BufferedImage(
                image.getWidth() + 2 * margin, image.getHeight() + 2 * margin, BufferedImage.TYPE_INT_RGB);
        var p = photo.createGraphics();
        p.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        p.setPaint(new GradientPaint(
                0, 0, new Color(0x4a, 0x3a, 0x33), 0, photo.getHeight(), new Color(0x26, 0x1e, 0x1b)));
        p.fillRect(0, 0, photo.getWidth(), photo.getHeight());
        p.rotate(Math.toRadians(1.8), photo.getWidth() / 2.0, photo.getHeight() / 2.0);
        p.setColor(new Color(0, 0, 0, 120));
        p.fillRect(margin + 16, margin + 22, image.getWidth(), image.getHeight());
        p.drawImage(image, margin, margin, null);
        p.setTransform(new AffineTransform());
        p.setPaint(new GradientPaint(
                0, 0, new Color(255, 228, 180, 36), photo.getWidth(), photo.getHeight(), new Color(30, 15, 0, 95)));
        p.fillRect(0, 0, photo.getWidth(), photo.getHeight());
        p.dispose();
        return photo;
    }
}
