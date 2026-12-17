package com.vaadin.demo.nordicsupply.ui.components;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.listbox.ListBox;
import com.vaadin.flow.component.page.Page;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.router.AfterNavigationEvent;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.vaadin.demo.nordicsupply.session.CurrentUser;
import com.vaadin.demo.nordicsupply.session.CurrentUser.SignedInUser;
import com.vaadin.demo.nordicsupply.session.Scopes;
import com.vaadin.demo.nordicsupply.ui.TestUi;

class UserSwitcherTest {

    private static final SignedInUser TEST_USER = new SignedInUser(1, "Test User", Scopes.ALL);
    private static final SignedInUser LARS = new SignedInUser(8, "Lars Nygaard", Scopes.FI_EE);

    private final SharedValueSignal<SignedInUser> signedIn = new SharedValueSignal<>(TEST_USER);

    private final CurrentUser currentUser = mock(CurrentUser.class);

    private final Page page = mock(Page.class);

    /** The test holds the UI in a field, because Flow keeps the current UI only as a weak reference. */
    private final UI ui = new UI() {
        @Override
        public Page getPage() {
            return page;
        }
    };

    @BeforeEach
    void setUpUiAndCurrentUser() {
        TestUi.withSession(ui);
        when(currentUser.all()).thenReturn(List.of(TEST_USER, LARS));
        when(currentUser.signal()).thenReturn(signedIn.asReadonly());
        when(currentUser.get()).thenAnswer(invocation -> signedIn.peek());
        doAnswer(invocation -> {
                    signedIn.set(invocation.getArgument(0));
                    return null;
                })
                .when(currentUser)
                .set(any());
    }

    @AfterEach
    void clearCurrentUi() {
        UI.setCurrent(null);
    }

    private UserSwitcher switcher(SignedInUser user) {
        signedIn.set(user);
        var switcher = new UserSwitcher(currentUser);
        ui.add(switcher);
        return switcher;
    }

    @Test
    void showsNameOfSelectedUser() {
        assertThat(switcher(LARS).getText()).isEqualTo("Lars Nygaard");
    }

    @Test
    void listsAllDemoUsersWithSelectedUserAsValue() {
        switcher(LARS);
        var users = users();

        assertThat(users.getListDataView().getItems()).containsExactly(TEST_USER, LARS);
        assertThat(users.getValue()).isEqualTo(LARS);
    }

    @Test
    void showsNameAndRegionOfEachUser() {
        switcher(TEST_USER);
        var users = users();

        assertThat(users.getItemRenderer().createComponent(LARS).getElement().getTextRecursively())
                .contains("Lars Nygaard")
                .contains("Finland and Estonia");
        assertThat(users.getItemRenderer()
                        .createComponent(TEST_USER)
                        .getElement()
                        .getTextRecursively())
                .contains("Head office");
    }

    @Test
    void selectingUserChangesSessionUserAndReloadsPage() {
        switcher(TEST_USER);

        users().setValue(LARS);

        verify(currentUser).set(LARS);
        verify(page).reload();
    }

    @Test
    void reloadsPageWhenAnotherTabSwitchesUser() {
        switcher(TEST_USER);

        signedIn.set(LARS);

        verify(page).reload();
    }

    @Test
    void selectingSessionUserInOutdatedTabReloadsPage() {
        switcher(TEST_USER);
        var users = users();
        when(currentUser.get()).thenReturn(LARS);

        users.setValue(LARS);

        verify(currentUser).set(LARS);
        verify(page).reload();
    }

    @Test
    void addsPopoverToUiNotToButton() {
        var switcher = switcher(TEST_USER);

        assertThat(switcher.getChildren()).noneMatch(Popover.class::isInstance);
        assertThat(ui.getChildren()).anyMatch(Popover.class::isInstance);
    }

    @Test
    void closesOpenPopoverOnNavigation() {
        var switcher = switcher(TEST_USER);
        popover().open();

        switcher.afterNavigation(mock(AfterNavigationEvent.class));

        assertThat(popover().isOpened()).isFalse();
    }

    private Popover popover() {
        return (Popover)
                ui.getChildren().filter(Popover.class::isInstance).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private ListBox<SignedInUser> users() {
        return (ListBox<SignedInUser>) popover()
                .getChildren()
                .filter(ListBox.class::isInstance)
                .findFirst()
                .orElseThrow();
    }
}
