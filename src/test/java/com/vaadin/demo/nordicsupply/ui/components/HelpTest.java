package com.vaadin.demo.nordicsupply.ui.components;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.UnorderedList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.vaadin.demo.nordicsupply.session.ShownReadmes;

class HelpTest {

    /** A view with a readme. */
    private static class ReadmeView extends Div implements HasReadme {

        private final String readme;

        ReadmeView(String name) {
            readme = "The " + name + " list.";
        }

        @Override
        public String readme() {
            return readme;
        }
    }

    /** A view with a readme and a documentation link. */
    private static class DocumentedView extends ReadmeView {

        DocumentedView() {
            super("Dashboard");
        }

        @Override
        public List<Link> readMore() {
            return List.of(new Link("AI-powered Grid", "https://vaadin.com/docs/grid", "the table widget"));
        }
    }

    private static class SectionedView extends Div implements HasReadme {

        private final String section;

        SectionedView(String section) {
            this.section = section;
        }

        @Override
        public String readme() {
            return null;
        }

        @Override
        public List<ReadmeSection> readmeSections() {
            return List.of(new ReadmeSection(section, "The details."));
        }
    }

    private static final class ClaimsView extends SectionedView {

        ClaimsView() {
            super("Claims");
        }
    }

    private static final class DashboardView extends SectionedView {

        DashboardView() {
            super("Dashboard");
        }
    }

    private final ShownReadmes session = new ShownReadmes();
    private final ReadmePopover popover = new ReadmePopover();

    /** Flow keeps the current UI only as a weak reference. This field keeps the UI alive during a test. */
    private final UI ui = new UI();

    @BeforeEach
    void setCurrentUi() {
        UI.setCurrent(ui);
    }

    @AfterEach
    void clearCurrentUi() {
        UI.setCurrent(null);
    }

    @Test
    void opensReadmeOnFirstVisit() {
        var help = help(session, popover);
        var view = new ReadmeView("Orders");

        help.follow(view, "Orders");

        assertThat(popover.isOpened()).isTrue();
        assertThat(popover.getTarget()).isSameAs(help);
        assertThat(help.isVisible()).isTrue();
        assertThat(view.getClassNames()).contains("first-visit");
    }

    @Test
    void showsDocumentationLinksWithReadme() {
        var help = help(session, popover);

        help.follow(new DocumentedView(), "Dashboard");

        assertThat(descendants(popover)
                        .filter(UnorderedList.class::isInstance)
                        .flatMap(Component::getChildren)
                        .map(item -> (Anchor) item.getChildren().findFirst().orElseThrow())
                        .map(Anchor::getHref))
                .containsExactly("https://vaadin.com/docs/grid");
    }

    /** The popover still gets the readme and the links, so that a click on Help can open it. */
    @Test
    void setsReadmeWithoutOpeningItOnLaterVisit() {
        var help = help(session, new ReadmePopover());
        help.follow(new DocumentedView(), "Dashboard");

        var reloadedPage = help(session, popover);
        reloadedPage.follow(new DocumentedView(), "Dashboard");

        assertThat(popover.isOpened()).isFalse();
        assertThat(descendants(popover).filter(UnorderedList.class::isInstance).flatMap(Component::getChildren))
                .hasSize(1);
    }

    @Test
    void addsPopoverToUiNotToButton() {
        var help = help(session, popover);

        ui.add(help);

        assertThat(popover.getTarget()).isSameAs(help);
        assertThat(help.getChildren()).noneMatch(ReadmePopover.class::isInstance);
        assertThat(ui.getChildren()).anyMatch(ReadmePopover.class::isInstance);
    }

    @Test
    void pageReloadSetsFirstVisitClassButDoesNotReopenReadme() {
        var firstTab = help(session, new ReadmePopover());
        firstTab.follow(new ReadmeView("Orders"), "Orders");

        var reloadedPage = help(session, popover);
        var firstVisitAfterReload = new ReadmeView("Orders");
        reloadedPage.follow(firstVisitAfterReload, "Orders");

        assertThat(popover.isOpened()).isFalse();
        assertThat(reloadedPage.isVisible()).isTrue();
        assertThat(firstVisitAfterReload.getClassNames()).contains("first-visit");
    }

    @Test
    void opensReadmeOfEachViewOnFirstVisit() {
        var help = help(session, popover);
        help.follow(new ReadmeView("Orders"), "Orders");
        popover.close();

        help.follow(new ReadmeView("Customers"), "Customers");

        assertThat(popover.isOpened()).isTrue();
    }

    @Test
    void opensSectionOnlyReadmeOfEachViewOnFirstVisit() {
        var help = help(session, popover);
        help.follow(new ClaimsView(), "Claims");
        popover.close();

        help.follow(new DashboardView(), "Dashboard");

        assertThat(popover.isOpened()).isTrue();
        assertThat(popover.getAriaLabel()).contains("Dashboard help");
    }

    @Test
    void keepsButtonAsPopoverTargetOnLaterVisit() {
        var help = help(session, popover);
        help.follow(new ReadmeView("Orders"), "Orders");
        popover.close();
        var laterVisit = new ReadmeView("Orders");

        help.follow(laterVisit, "Orders");

        assertThat(popover.getTarget()).isSameAs(help);
        assertThat(popover.isOpenOnClick()).isTrue();
        assertThat(laterVisit.getClassNames()).doesNotContain("first-visit");
    }

    @Test
    void hidesHelpForViewWithoutReadme() {
        var help = help(session, popover);
        var view = new Div();

        help.follow(view, "Home");

        assertThat(popover.isOpened()).isFalse();
        assertThat(help.isVisible()).isFalse();
        assertThat(view.getClassNames()).contains("first-visit");
    }

    @Test
    void setsFirstVisitClassOnlyOnceForViewWithoutReadme() {
        var help = help(session, popover);
        help.follow(new Div(), "Home");
        var laterVisit = new Div();

        help.follow(laterVisit, "Home");

        assertThat(laterVisit.getClassNames()).doesNotContain("first-visit");
    }

    @Test
    void showsHelpAgainForNextViewWithReadme() {
        var help = help(session, popover);
        help.follow(new Div(), "Home");

        help.follow(new ReadmeView("Orders"), "Orders");

        assertThat(help.isVisible()).isTrue();
    }

    @Test
    void closesOpenReadmeOnNavigation() {
        var help = help(session, popover);
        help.follow(new ReadmeView("Orders"), "Orders");

        help.follow(new Div(), "Home");

        assertThat(popover.isOpened()).isFalse();
    }

    private Help help(ShownReadmes shownReadmes, ReadmePopover readmePopover) {
        return new Help(shownReadmes, readmePopover, (currentUi, command) -> command.run());
    }

    private java.util.stream.Stream<Component> descendants(Component root) {
        return java.util.stream.Stream.concat(
                java.util.stream.Stream.of(root), root.getChildren().flatMap(this::descendants));
    }
}
