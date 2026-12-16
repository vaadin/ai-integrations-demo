package com.vaadin.demo.nordicsupply.ui.components;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.icon.SvgIcon;

import com.vaadin.demo.nordicsupply.session.ShownReadmes;

/**
 * The Help button in the navigation drawer. It opens the readme of the current view in a {@link ReadmePopover}.
 * <p>
 * The main layout calls {@link #follow} after each navigation. The button is visible only for a view with a readme.
 * The readme of such a view also opens automatically once per session, three seconds after the view is shown for the
 * first time. The Home view has no readme and therefore no Help button.
 * <p>
 * {@code follow} also sets the CSS class {@code first-visit} on a view for three seconds, the first time the view is
 * shown after the browser page was loaded. The stylesheets use the class for the entry animations.
 * <p>
 * The popover has this button as its target but is not a child of the button. Flow adds the popover to the UI, so it
 * is visible even when the drawer is closed on a small screen.
 */
public class Help extends Button {

    private static final int FIRST_VISIT_MILLIS = 3_000;

    private final ShownReadmes shownReadmes;
    private final ReadmePopover popover;
    private final BiConsumer<UI, Runnable> firstVisitScheduler;
    private final Set<String> visited = new HashSet<>();

    /**
     * @param shownReadmes the readmes that have already opened automatically in this session
     * @param popover the popover that shows the readmes
     */
    public Help(ShownReadmes shownReadmes, ReadmePopover popover) {
        this(shownReadmes, popover, Help::openAfterFirstVisit);
    }

    Help(ShownReadmes shownReadmes, ReadmePopover popover, BiConsumer<UI, Runnable> firstVisitScheduler) {
        super("Help", new SvgIcon("icons/life-buoy.svg"));
        this.shownReadmes = shownReadmes;
        this.popover = popover;
        this.firstVisitScheduler = firstVisitScheduler;
        addClassName("rail-button");
        popover.setTarget(this);
    }

    /**
     * Updates the button and the popover for the view that the user navigated to. Sets the {@code first-visit} class
     * on the view's first visit and shows the button when the view has a readme. Opens the readme when the session
     * has not shown it yet. Otherwise closes a readme that is still open from the previous view.
     *
     * @param title the page title of the view, used in the accessible label of the popover
     */
    public void follow(Component view, String title) {
        var readme = view instanceof HasReadme withReadme ? withReadme.readme() : null;
        var sections =
                view instanceof HasReadme withReadme ? withReadme.readmeSections() : List.<HasReadme.ReadmeSection>of();
        var readMore = view instanceof HasReadme withReadme ? withReadme.readMore() : List.<HasReadme.Link>of();
        var showHelp = (readme != null || !sections.isEmpty() || !readMore.isEmpty());
        var introduction = readme != null ? readme : view.getClass().getName();
        var firstVisit = visited.add(introduction);
        view.getElement().getClassList().set("first-visit", firstVisit);
        if (firstVisit) {
            view.getElement()
                    .executeJs("setTimeout(() => this.classList.remove('first-visit'), $0)", FIRST_VISIT_MILLIS);
        }
        setVisible(showHelp);
        if (showHelp && shownReadmes.firstTime(introduction)) {
            popover.setReadme(title, readme, sections, readMore);
            firstVisitScheduler.accept(UI.getCurrent(), () -> popover.show(title, readme, sections, readMore));
        } else {
            popover.close();
            if (showHelp) {
                popover.setReadme(title, readme, sections, readMore);
            }
        }
    }

    private static void openAfterFirstVisit(UI ui, Runnable command) {
        Thread.startVirtualThread(() -> {
            try {
                Thread.sleep(FIRST_VISIT_MILLIS);
                ui.access(command::run);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
    }
}
