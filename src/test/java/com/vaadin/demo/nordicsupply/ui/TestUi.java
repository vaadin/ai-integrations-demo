package com.vaadin.demo.nordicsupply.ui;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.page.ExtendedClientDetails;
import com.vaadin.flow.function.DeploymentConfiguration;
import com.vaadin.flow.router.Location;
import com.vaadin.flow.server.Command;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.VaadinServiceEventBus;
import com.vaadin.flow.server.VaadinSession;

/**
 * Creates a {@link UI} with a Vaadin session for tests, for example for tests that run an {@code AiOrchestrator}.
 * The test thread holds the session lock. The mocked service runs every {@code ui.access} command immediately on the
 * calling thread and does not wait for the session lock. A scripted model must therefore respond on the test thread.
 * <p>
 * A test must keep the UI in a field. Vaadin holds the current UI only through a weak reference, so a garbage
 * collection could otherwise clear it during the test.
 */
public final class TestUi {

    private TestUi() {}

    /** Creates a UI with a session and sets it as the current UI. */
    public static UI withSession() {
        return withSession(new UI());
    }

    /**
     * Gives the UI a session and sets it as the current UI. Use this method when the test needs its own UI subclass
     * or mock, for example to replace the page.
     * <p>
     * The session is also needed for signals. A signal effect of a component runs immediately only while the thread
     * holds the session lock. Under a UI without a session, the effect would be queued for {@code ui.access} and
     * would never run.
     */
    public static <T extends UI> T withSession(T ui) {
        var lock = new ReentrantLock();
        var service = mock(VaadinService.class);
        // A real service always has an event bus, and Flow publishes data provider queries on it.
        when(service.getEventBus()).thenReturn(new VaadinServiceEventBus(service));
        when(service.accessSession(any(), any())).thenAnswer(call -> {
            call.getArgument(1, Command.class).execute();
            return CompletableFuture.completedFuture(null);
        });
        var session = new VaadinSession(service) {
            @Override
            public Lock getLockInstance() {
                return lock;
            }
        };
        session.lock();
        ui.getInternals().setSession(session);
        UI.setCurrent(ui);
        return ui;
    }

    /**
     * Sets the browser time zone of the UI. Flow normally receives it with the client details when a UI is created.
     * All other client details stay {@code null}.
     */
    public static void inTimeZone(UI ui, String zoneId) {
        ui.getInternals()
                .setExtendedClientDetails(new ExtendedClientDetails(
                        ui, null, null, null, null, null, null, null, null, null, null, zoneId, null, null, null, null,
                        null, null, null));
    }

    /** Makes a UI from {@link #withSession} show an empty view at the given path, like a navigation does. */
    public static void showRoute(UI ui, String path) {
        // showRouteTarget reads the deployment configuration, which the mocked service does not have.
        when(ui.getSession().getService().getDeploymentConfiguration()).thenReturn(mock(DeploymentConfiguration.class));
        ui.getInternals().showRouteTarget(new Location(path), new Div(), List.of());
    }
}
