package com.vaadin.demo.nordicsupply.ui.components;

import java.util.List;

import com.vaadin.flow.component.Text;
import com.vaadin.flow.component.accordion.Accordion;
import com.vaadin.flow.component.accordion.AccordionPanel;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.AnchorTarget;
import com.vaadin.flow.component.html.ListItem;
import com.vaadin.flow.component.html.UnorderedList;
import com.vaadin.flow.component.markdown.Markdown;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.popover.PopoverPosition;
import com.vaadin.flow.component.popover.PopoverVariant;

/**
 * The popover that shows the readme of a view. Its target is the Help button in the navigation drawer. It shows the
 * readme as Markdown, further sections as accordion panels, and the documentation links of the view in a "Read More"
 * panel. This panel is hidden when the view has no links.
 * <p>
 * The links are {@link Anchor} components and not Markdown links, because {@code vaadin-markdown} removes the
 * {@code target} attribute of a link. Each link opens in a new tab, so the demo stays open.
 */
public class ReadmePopover extends Popover {

    private final Markdown body = new Markdown();
    private Accordion sections;
    private final UnorderedList readMoreLinks = new UnorderedList();
    private final AccordionPanel readMoreSection = new AccordionPanel("Read More", readMoreLinks);

    public ReadmePopover() {
        setPosition(PopoverPosition.END_BOTTOM);
        setModal(false);
        addThemeVariants(PopoverVariant.ARROW);
        addClassNames("help");
    }

    /**
     * Replaces the content of the popover with the readme, the sections and the documentation links of a view. The
     * title of the view becomes part of the accessible label.
     */
    public void setReadme(
            String title, String readme, List<HasReadme.ReadmeSection> readmeSections, List<HasReadme.Link> links) {
        setAriaLabel(title + " help");
        removeAll();

        body.setContent(readme);
        if (readme != null) {
            add(body);
        }

        sections = new Accordion();
        add(sections);

        for (var section : readmeSections) {
            sections.add(section.summary(), new Markdown(section.content()));
        }

        sections.add(readMoreSection);
        readMoreSection.setVisible(!links.isEmpty());
        readMoreSection.addClassName("read-more");
        readMoreLinks.removeAll();
        for (var link : links) {
            var anchor = new Anchor(link.href(), link.text());
            anchor.setTarget(AnchorTarget.BLANK);
            readMoreLinks.add(new ListItem(anchor, new Text(link.note())));
        }
    }

    /** Sets the content as {@link #setReadme} does and opens the popover. */
    public void show(String title, String readme, List<HasReadme.ReadmeSection> sections, List<HasReadme.Link> links) {
        setReadme(title, readme, sections, links);
        open();
    }
}
