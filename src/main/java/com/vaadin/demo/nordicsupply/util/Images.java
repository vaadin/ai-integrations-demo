package com.vaadin.demo.nordicsupply.util;

import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Optional;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Encodes images as PNG or JPEG and reads the size of an encoded image. The demo uses the encoders for the generated
 * example documents and for the PDF pages that the attachment viewer renders.
 */
public final class Images {

    private Images() {}

    /**
     * Encodes an image as PNG. The demo uses PNG for screenshots and rendered PDF pages.
     *
     * @throws UncheckedIOException when the image writer fails. This is not expected with an in-memory stream.
     */
    public static byte[] png(BufferedImage image) {
        var out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException("could not encode the image as PNG", e);
        }
        return out.toByteArray();
    }

    /**
     * Encodes an image as JPEG with the given compression quality. The demo uses JPEG for photographs.
     *
     * @throws UncheckedIOException when the image writer fails. This is not expected with an in-memory stream.
     */
    public static byte[] jpeg(BufferedImage image, float quality) {
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        var parameters = writer.getDefaultWriteParam();
        parameters.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        parameters.setCompressionQuality(quality);
        var out = new ByteArrayOutputStream();
        try (var stream = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(stream);
            writer.write(null, new IIOImage(image, null, null), parameters);
        } catch (IOException e) {
            throw new UncheckedIOException("could not encode the image as JPEG", e);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    /**
     * Returns the width and height of an encoded image, or empty when the JDK cannot read the bytes as an image. The
     * claims view adds the size of an attached image to the prompt, so that the model can report positions on it.
     */
    public static Optional<Dimension> size(byte[] image) {
        try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(image))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return Optional.empty();
            }
            var reader = readers.next();
            try {
                reader.setInput(in);
                return Optional.of(new Dimension(reader.getWidth(0), reader.getHeight(0)));
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
