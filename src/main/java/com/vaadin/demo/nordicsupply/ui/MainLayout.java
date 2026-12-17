package com.vaadin.demo.nordicsupply.ui;

import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.AnchorTarget;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.orderedlayout.Scroller;
import com.vaadin.flow.component.orderedlayout.ScrollerVariant;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import com.vaadin.flow.router.AfterNavigationEvent;
import com.vaadin.flow.router.AfterNavigationObserver;
import com.vaadin.flow.router.Layout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.server.menu.MenuConfiguration;

import com.vaadin.demo.nordicsupply.ai.budget.UsageLog;
import com.vaadin.demo.nordicsupply.feedback.FeedbackLimit;
import com.vaadin.demo.nordicsupply.feedback.SlackFeedback;
import com.vaadin.demo.nordicsupply.session.CurrentUser;
import com.vaadin.demo.nordicsupply.session.ShownReadmes;
import com.vaadin.demo.nordicsupply.session.Visit;
import com.vaadin.demo.nordicsupply.ui.components.FeedbackButton;
import com.vaadin.demo.nordicsupply.ui.components.FeedbackDialog;
import com.vaadin.demo.nordicsupply.ui.components.Help;
import com.vaadin.demo.nordicsupply.ui.components.POIIndicator;
import com.vaadin.demo.nordicsupply.ui.components.ReadmePopover;
import com.vaadin.demo.nordicsupply.ui.components.UserSwitcher;
import com.vaadin.demo.nordicsupply.ui.views.ActivityLogView;
import com.vaadin.demo.nordicsupply.ui.views.DashboardView;

/**
 * The application layout that wraps every view. Its drawer contains the company name, the navigation and a footer.
 * There is no top bar, because each view has its own heading.
 */
@Layout
public class MainLayout extends AppLayout implements AfterNavigationObserver {

    public static final String COMPANY = "Nordic Supply";

    private final Help help;
    private final Visit visit;
    private final UsageLog usage;

    public MainLayout(
            ShownReadmes shownReadmes,
            CurrentUser currentUser,
            Visit visit,
            UsageLog usage,
            SlackFeedback slackFeedback,
            FeedbackLimit feedbackLimit) {
        this.visit = visit;
        this.usage = usage;
        getElement().setAttribute("no-scroll", "");

        var mark = new Div(new SvgIcon("icons/compass.svg"));
        mark.addClassName("mark");
        var name = new Span(COMPANY);
        name.addClassName("name");
        var wordmark = new Div(mark, name);
        wordmark.addClassName("wordmark");

        var nav = new SideNav();
        for (var entry : MenuConfiguration.getMenuEntries()) {
            var item = new SideNavItem(entry.title(), entry.menuClass(), new SvgIcon(entry.icon()));
            if (entry.menuClass() == DashboardView.class) {
                item.setSuffixComponent(
                        new POIIndicator("Start here: the self-service dashboard the demo is built around"));
            }
            nav.addItem(item);
        }
        var scroller = new Scroller(nav);
        scroller.addClassName("rail-nav");
        scroller.addThemeVariants(ScrollerVariant.OVERFLOW_INDICATORS);

        var foot = new SideNav();
        foot.addClassName("rail-foot");
        foot.addItem(new SideNavItem("Activity Log", ActivityLogView.class, new SvgIcon("icons/clipboard-list.svg")));

        help = new Help(shownReadmes, new ReadmePopover());

        var powered = new Anchor("https://vaadin.com", new SvgIcon("icons/vaadin.svg"), new Span("Powered by Vaadin"));
        powered.setTarget(AnchorTarget.BLANK);
        powered.addClassName("powered-by");

        addToDrawer(wordmark, scroller);
        if (slackFeedback.isOn()) {
            addToDrawer(new FeedbackButton(new FeedbackDialog(slackFeedback, feedbackLimit, visit, currentUser)));
        }
        addToDrawer(foot, help, new UserSwitcher(currentUser), powered);
    }

    /**
     * The title for the readme comes from the view's {@code @PageTitle} annotation.
     * {@code MenuConfiguration.getPageHeader} is not suitable, because it uses the application's
     * {@code PageTitleGenerator}, which adds the application name for the browser tab.
     */
    @Override
    public void afterNavigation(AfterNavigationEvent event) {
        var view = getContent();
        var title = view.getClass().getAnnotation(PageTitle.class);
        help.follow(view, title != null ? title.value() : "");
        usage.viewOpened(visit.id(), "/" + event.getLocation().getPath());
    }
}
