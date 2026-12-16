package com.vaadin.demo.nordicsupply.ui.views;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.badge.Badge;
import com.vaadin.flow.component.badge.BadgeVariant;
import com.vaadin.flow.component.card.Card;
import com.vaadin.flow.component.card.CardVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.AnchorTarget;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouterLink;

import com.vaadin.demo.nordicsupply.config.DemoClock;
import com.vaadin.demo.nordicsupply.session.CurrentUser;
import com.vaadin.demo.nordicsupply.ui.MainLayout;

/**
 * The home page. It describes the demo and links to the Dashboard and Claims views, to the documentation, to the
 * source code and to Vaadin Start. The page has no readme of its own, because it is the introduction to the demo.
 * <p>
 * The greeting uses the time of day in the time zone of the user's browser. The date below it comes from
 * {@link DemoClock}, which always returns the date of the bundled dataset.
 */
@Route("")
@PageTitle("Home")
@Menu(order = 0, title = "Home", icon = "icons/house.svg")
public class HomeView extends PageView {

    private static final String DOCS = "https://vaadin.com/docs/latest/flow/ai-support";
    private static final String SOURCE = "https://github.com/vaadin/ai-integrations-demo";
    private static final String START = "https://start.vaadin.com";

    private static DateTimeFormatter formatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH);

    public HomeView(CurrentUser currentUser) {
        super(
                "home",
                "Good " + timeOfDay(LocalTime.now(DemoClock.forVisitor(UI.getCurrent()))) + ", "
                        + currentUser.get().name(),
                LocalDate.now(DemoClock.CLOCK).format(formatter),
                "Home");

        var aboutTitle = new H2("About This Demo");
        aboutTitle.addClassName("about-title");
        var intro = new Paragraph(MainLayout.COMPANY + " is a fictional outdoor-equipment wholesaler, and this "
                + "application is its back office, built to showcase Vaadin AI integrations. The orders, "
                + "claims and catalogue are generated data; the AI features call a live model.");
        intro.addClassName("intro");
        var about = new Div(aboutTitle, intro);
        about.addClassName("about");

        var tryTitle = new H2("Try These");
        tryTitle.addClassName("section-title");
        var badge = new Badge("Start Here");
        badge.addThemeVariants(BadgeVariant.FILLED);
        var cards = new Div(
                tryCard(
                        "Dashboard",
                        badge,
                        "Ask a question about orders, shipments or claims and get a chart or a table.",
                        DashboardView.class),
                tryCard(
                        "Claims",
                        null,
                        "Drop a customer's complaint and let the AI fill in the claim form.",
                        ClaimsView.class));
        cards.addClassName("start-cards");

        var readMore = new H2("Learn More");
        readMore.addClassName("section-title");
        var docs = new Div(
                card("AI support in Vaadin Flow", "The documentation of Vaadin's AI components.", DOCS),
                card("Source code", "This application's code, to read, clone and run.", SOURCE),
                card(
                        "Start a project",
                        "Generate a Vaadin project of your own and add the AI components to it.",
                        START));
        docs.addClassName("start-cards");
        add(about, tryTitle, cards, readMore, docs);
    }

    /** Creates a card that links to a view of the demo. */
    private static RouterLink tryCard(String title, Component badge, String text, Class<? extends Component> view) {
        var card = new Card();
        card.addThemeVariants(CardVariant.ELEVATED);
        card.setTitle(title, 3);
        card.setHeaderSuffix(badge);
        card.add(text);
        var link = new RouterLink(view);
        link.add(card);
        link.addClassName("start-card");
        return link;
    }

    /** Creates a card that links to an external page, which opens in a new tab. */
    private static Anchor card(String title, String text, String href) {
        var card = new Card();
        card.setTitle(title, 3);
        card.add(text);
        var link = new Anchor(href, card);
        link.setTarget(AnchorTarget.BLANK);
        link.addClassName("start-card");
        return link;
    }

    private static String timeOfDay(LocalTime time) {
        int hour = time.getHour();

        if (hour < 12) {
            return "Morning";
        } else if (hour < 17) {
            return "Afternoon";
        } else if (hour < 21) {
            return "Evening";
        } else {
            return "Late Evening";
        }
    }
}
