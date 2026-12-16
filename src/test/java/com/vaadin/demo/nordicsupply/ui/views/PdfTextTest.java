package com.vaadin.demo.nordicsupply.ui.views;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import com.vaadin.flow.component.ai.common.Rect;
import org.apache.pdfbox.Loader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.vaadin.demo.nordicsupply.examples.PaintedExamples;

/**
 * The tests use the "Damaged pallet" example. Its first page is an exported email. Its second page is a scanned
 * delivery note with handwriting and a stamp.
 */
class PdfTextTest {

    /** An estimate in the centre of the page, for tests in which the choice of the occurrence does not matter. */
    private static final Rect ANYWHERE = new Rect(0.5, 0.5, 0.01, 0.01);

    private static PdfText damagedPallet;

    @BeforeAll
    static void loadDamagedPalletExample() throws IOException {
        var example = PaintedExamples.named("Damaged pallet.pdf");
        try (var document = Loader.loadPDF(example.attachment().data())) {
            damagedPallet = PdfText.of(document, AttachmentViewer.MAX_PAGES);
        }
    }

    @Test
    void returnsOneBoxForSnippetOnOneLine() {
        var boxes = damagedPallet.find("KA9456355659", 2, ANYWHERE).orElseThrow();

        assertThat(boxes).singleElement().satisfies(box -> {
            assertThat(box.x()).isBetween(0.0, 0.5);
            assertThat(box.y()).isBetween(0.2, 0.4);
            assertThat(box.width()).isBetween(0.05, 0.4);
            assertThat(box.height()).isBetween(0.005, 0.05);
        });
    }

    @Test
    void returnsOneBoxPerLineForSnippetAcrossLineBreak() {
        // The snippet contains a line break that is part of the text. A wrapped paragraph would not work, because
        // the position of the wrap depends on the platform's fonts.
        var boxes = damagedPallet
                .find("Ridge Sport & Fritid Oy Kauppakatu 5", 1, ANYWHERE)
                .orElseThrow();

        assertThat(boxes).hasSize(2);
        assertThat(boxes.get(0).y()).isLessThan(boxes.get(1).y());
    }

    @Test
    void findsHandwritingAndStampText() {
        assertThat(damagedPallet.find("2 cartons wet - 6 jackets damaged", 2, ANYWHERE))
                .hasValueSatisfying(boxes -> assertThat(boxes).hasSize(1));
        assertThat(damagedPallet.find("RECEIVED WITH REMARKS", 2, ANYWHERE)).isPresent();
    }

    @Test
    void ignoresCaseAndWhitespace() {
        assertThat(damagedPallet.find("top LAYER   crushed,\nstretch wrap torn", 2, ANYWHERE))
                .isPresent();
    }

    @Test
    void picksOccurrenceNearestToEstimate() {
        // The shipment number occurs in the subject, in the attachment name and in the message body.
        var subject = new Rect(0.6, 0.05, 0.2, 0.02);
        var message = new Rect(0.2, 0.6, 0.2, 0.02);
        var top = damagedPallet.find("SH-2026-007291", 1, subject).orElseThrow();
        var bottom = damagedPallet.find("SH-2026-007291", 1, message).orElseThrow();

        assertThat(top.getFirst().y()).isLessThan(bottom.getFirst().y());
    }

    @Test
    void returnsEmptyForSnippetNotOnPage() {
        assertThat(damagedPallet.find("SO-2026-999999", 1, ANYWHERE)).isEmpty();
        assertThat(damagedPallet.find("RECEIVED WITH REMARKS", 1, ANYWHERE)).isEmpty();
        assertThat(damagedPallet.find("SO-2026-006830", 3, ANYWHERE)).isEmpty();
        assertThat(damagedPallet.find(" ", 1, ANYWHERE)).isEmpty();
    }
}
