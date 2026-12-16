package com.vaadin.demo.nordicsupply.ui.components;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.avatar.Avatar;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.listbox.ListBox;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.popover.PopoverPosition;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.router.AfterNavigationEvent;
import com.vaadin.flow.router.AfterNavigationObserver;
import com.vaadin.flow.signals.Signal;

import com.vaadin.demo.nordicsupply.session.CurrentUser;
import com.vaadin.demo.nordicsupply.session.CurrentUser.SignedInUser;

/**
 * The user switcher in the navigation drawer. The demo has no login. The button shows the name and the initials of
 * the selected demo user, and its popover lists all demo users with their regions.
 * <p>
 * Selecting a user changes the user of the whole session. Every browser tab of the session then reloads its page, so
 * that each view is created again for the new user.
 * <p>
 * The popover is modal, and it is not a child of the drawer. Flow adds it to the UI, so the drawer cannot hide the
 * open popover when it closes on a small screen. The popover closes on navigation.
 */
public class UserSwitcher extends Button implements AfterNavigationObserver {

    private final Popover popover;

    public UserSwitcher(CurrentUser currentUser) {
        super(currentUser.get().name(), new Avatar(currentUser.get().name()));
        var user = currentUser.get();
        addClassNames("rail-button");
        var dropdownIcon = new SvgIcon("icons/chevron-down.svg");
        dropdownIcon.addClassName("dropdown");
        setSuffixComponent(dropdownIcon);

        var users = new ListBox<SignedInUser>();
        users.setItems(currentUser.all());
        users.setValue(user);
        users.setRenderer(new ComponentRenderer<>(UserSwitcher::item));
        users.addValueChangeListener(event -> {
            if (event.getValue() != null) {
                currentUser.set(event.getValue());
            }
        });
        users.getElement().setAttribute("autofocus", "");

        popover = new Popover(users);
        popover.setTarget(this);
        popover.setModal(true);
        popover.setAriaLabel("Switch user");
        popover.setPosition(PopoverPosition.TOP_START);

        // The effect runs when the selected user changes, in this tab or in another tab of the session. It reloads
        // the page, so that every view is created again for the new user.
        Signal.effect(this, context -> {
            currentUser.signal().get();
            if (!context.isInitialRun()) {
                UI.getCurrent().getPage().reload();
            }
        });
    }

    /** Closes the popover when it is still open after a navigation. */
    @Override
    public void afterNavigation(AfterNavigationEvent event) {
        popover.close();
    }

    /** Creates the list item for a demo user: the avatar with the initials, the name and the region. */
    private static Div item(SignedInUser user) {
        var name = new Div(user.name());
        name.addClassName("name");
        var region = new Div(user.scope().label());
        region.addClassName("region");
        var item = new Div(new Avatar(user.name()), new Div(name, region));
        item.addClassName("user-item");
        return item;
    }
}
